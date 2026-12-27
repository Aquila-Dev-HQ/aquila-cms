package dev.aquilacms.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.coreapp.docs.base.AbstractDoc;
import com.example.coreapp.docs.base.DefaultDoc;
import com.example.coreapp.docs.module.DocNote;
import com.example.coreapp.docs.module.DocSeo;
import com.example.coreapp.docs.module.Rack;
import com.example.coreapp.docs.module.Shelf;
import com.example.coreapp.docs.replaced.SiteDoc;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.PluralAttribute;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.hibernate.Hibernate;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/** Helpers shared by the integration tests that start the {@code com.example.coreapp.docs} apps. */
final class DocsAssertions {

    private DocsAssertions() {
    }

    /** The class that every {@code AbstractDoc} association of an app must point at. */
    record ActiveDoc(Class<? extends AbstractDoc> type, Supplier<AbstractDoc> constructor, String table) {

        static final ActiveDoc DEFAULT = new ActiveDoc(DefaultDoc.class, DefaultDoc::new, "DEFAULT_DOC");
        static final ActiveDoc SITE = new ActiveDoc(SiteDoc.class, SiteDoc::new, "SITE_DOC");

        AbstractDoc newDoc(String title) {
            AbstractDoc doc = constructor.get();
            doc.setTitle(title);
            return doc;
        }
    }

    /**
     * Starts an app on its own empty in-memory database.
     *
     * <p>The settings go in as command-line arguments ({@code --key=value}) because Spring ranks its sources
     * of settings, and arguments beat {@code application.yml}. {@code SpringApplicationBuilder.properties(...)}
     * only supplies fallbacks, used when no other source has the setting, so the database URL in the test
     * {@code application.yml} would win and the apps would share one database.
     *
     * @param properties extra settings, each {@code key=value}
     */
    static ConfigurableApplicationContext start(Class<?> app, String... properties) {
        String[] args = Stream.concat(
                        Stream.of("spring.datasource.url=jdbc:h2:mem:" + UUID.randomUUID()), Stream.of(properties))
                .map(p -> "--" + p)
                .toArray(String[]::new);
        return new SpringApplicationBuilder(app).run(args);
    }

    /**
     * The class Hibernate thinks an association points at: the attribute's type, or the element type of a
     * collection. It is read from the metamodel (Hibernate's own description of the mapped classes) because
     * the Java field still says {@code AbstractDoc}.
     */
    static Class<?> targetType(EntityManagerFactory emf, Class<?> entity, String attribute) {
        Attribute<?, ?> a = emf.getMetamodel().entity(entity).getAttribute(attribute);
        return a instanceof PluralAttribute<?, ?, ?> p ? p.getElementType().getJavaType() : a.getJavaType();
    }

    /**
     * The table a foreign key column references, from H2's catalogue. {@code queryForObject} fails unless
     * exactly one row comes back, so a missing or a second foreign key is an error rather than a wrong answer.
     */
    static String fkTarget(JdbcTemplate jdbc, String table, String column) {
        return jdbc.queryForObject("""
                select target.TABLE_NAME
                from INFORMATION_SCHEMA.KEY_COLUMN_USAGE k
                join INFORMATION_SCHEMA.REFERENTIAL_CONSTRAINTS r
                  on r.CONSTRAINT_SCHEMA = k.CONSTRAINT_SCHEMA and r.CONSTRAINT_NAME = k.CONSTRAINT_NAME
                join INFORMATION_SCHEMA.TABLE_CONSTRAINTS target
                  on target.CONSTRAINT_SCHEMA = r.UNIQUE_CONSTRAINT_SCHEMA
                 and target.CONSTRAINT_NAME = r.UNIQUE_CONSTRAINT_NAME
                where k.TABLE_NAME = ? and k.COLUMN_NAME = ?
                """, String.class, table.toUpperCase(Locale.ROOT), column.toUpperCase(Locale.ROOT));
    }

    static void assertMetamodelTargets(ConfigurableApplicationContext ctx, ActiveDoc active) {
        var emf = ctx.getBean(EntityManagerFactory.class);
        assertThat(targetType(emf, active.type(), "parent")).isEqualTo(active.type());
        for (String attribute : List.of("featured", "cover", "docs", "tagged", "contents", "pinned")) {
            assertThat(targetType(emf, Shelf.class, attribute)).as(attribute).isEqualTo(active.type());
        }
        assertThat(targetType(emf, DocSeo.class, "target")).isEqualTo(active.type());
        assertThat(targetType(emf, DocNote.class, "target")).isEqualTo(active.type());
    }

    /** One {@code <mapped-superclass>} override of {@code Labelled.label} must reach both entities inheriting it. */
    static void assertSharedMappedSuperclassTargets(ConfigurableApplicationContext ctx, ActiveDoc active) {
        var emf = ctx.getBean(EntityManagerFactory.class);
        assertThat(targetType(emf, Shelf.class, "label")).isEqualTo(active.type());
        assertThat(targetType(emf, Rack.class, "label")).isEqualTo(active.type());
    }

    static void assertForeignKeys(ConfigurableApplicationContext ctx, ActiveDoc active) {
        var jdbc = ctx.getBean(JdbcTemplate.class);
        // The column names also prove @JoinColumn and @JoinTable survived: Hibernate's own defaults would be
        // cover_id, label_id, docs_id, tagged_id and target_id.
        assertThat(fkTarget(jdbc, "shelf", "featured_id")).isEqualTo(active.table());
        assertThat(fkTarget(jdbc, "shelf", "cover_doc_id")).isEqualTo(active.table());
        assertThat(fkTarget(jdbc, "shelf_docs", "doc_id")).isEqualTo(active.table());
        assertThat(fkTarget(jdbc, "shelf_tagged", "doc_id")).isEqualTo(active.table());
        assertThat(fkTarget(jdbc, "doc_seo", "id")).isEqualTo(active.table());
        assertThat(fkTarget(jdbc, "doc_note", "id")).isEqualTo(active.table());
        assertThat(fkTarget(jdbc, "shelf", "label_doc_id")).isEqualTo(active.table());
        assertThat(fkTarget(jdbc, "rack", "label_doc_id")).isEqualTo(active.table());
        assertThat(fkTarget(jdbc, active.table(), "parent_id")).isEqualTo(active.table());

        // Shelf.pinned is a one-to-many: its foreign key sits in the docs' table and points back at the shelf. So
        // retargeting shows in which table has the column. Without @JoinColumn there would be a join table.
        assertThat(fkTarget(jdbc, active.table(), "pinned_shelf_id")).isEqualTo("SHELF");

        // @OrderColumn survived, in the join table of docs and in the docs' own table for pinned.
        assertThat(columnExists(jdbc, "shelf_docs", "position")).isTrue();
        assertThat(columnExists(jdbc, active.table(), "pin_position")).isTrue();
    }

    private static boolean columnExists(JdbcTemplate jdbc, String table, String column) {
        return jdbc.queryForObject("""
                select count(*) from INFORMATION_SCHEMA.COLUMNS where TABLE_NAME = ? and COLUMN_NAME = ?
                """, Integer.class, table.toUpperCase(Locale.ROOT), column.toUpperCase(Locale.ROOT)) == 1;
    }

    /**
     * {@code runInTransaction} opens a new {@code EntityManager}, runs the block in a transaction and closes it.
     * A new one matters: an {@code EntityManager} remembers the objects it saved, so reading back through the
     * same one would return them without asking the database.
     */
    static void assertSaveFindAndJoin(ConfigurableApplicationContext ctx, ActiveDoc active) {
        var emf = ctx.getBean(EntityManagerFactory.class);
        AbstractDoc d1 = active.newDoc("a");
        AbstractDoc d2 = active.newDoc("b");
        Shelf saved = new Shelf();
        emf.runInTransaction(em -> {
            em.persist(d1);
            em.persist(d2);
            saved.setDocs(List.of(d2, d1));
            saved.setTagged(List.of(d1, d2));
            saved.setPinned(List.of(d2, d1));
            saved.setFeatured(active.newDoc("featured"));    // never persisted by hand: the cascade must do it
            saved.setCover(d1);
            saved.setLabel(d1);
            em.persist(saved);

            DocSeo seo = new DocSeo();
            seo.setTarget(d1);
            em.persist(seo);
            DocNote note = new DocNote();
            note.setTarget(d1);
            em.persist(note);
        });

        emf.runInTransaction(em -> {
            Shelf shelf = em.find(Shelf.class, saved.getId());
            // First, before anything below loads d1: LAZY means the cover is still an unloaded stand-in.
            assertThat(Hibernate.isInitialized(shelf.getCover())).isFalse();
            assertThat(shelf.getFeatured().getId()).isNotNull();
            assertThat(shelf.getDocs()).extracting(AbstractDoc::getId).containsExactly(d2.getId(), d1.getId());
            assertThat(shelf.getTagged()).extracting(AbstractDoc::getTitle).containsExactly("b", "a");
            // Not the order of the ids, so only @OrderColumn can bring it back.
            assertThat(shelf.getPinned()).extracting(AbstractDoc::getId).containsExactly(d2.getId(), d1.getId());

            assertThat(em.createQuery("select s from Shelf s join s.docs d where d.id = :id", Shelf.class)
                    .setParameter("id", d1.getId()).getResultList()).containsExactly(shelf);

            // @MapsId survived: each extension row is found by the doc's own id.
            assertThat(em.find(DocSeo.class, d1.getId()).getTarget()).isInstanceOf(active.type());
            assertThat(em.find(DocNote.class, d1.getId()).getTarget()).isInstanceOf(active.type());
        });
    }

    static void assertInverseOneToManyReadsBack(ConfigurableApplicationContext ctx, ActiveDoc active) {
        var emf = ctx.getBean(EntityManagerFactory.class);
        AbstractDoc d1 = active.newDoc("a");
        Shelf saved = new Shelf();
        emf.runInTransaction(em -> {
            em.persist(saved);
            d1.setShelf(saved);
            em.persist(d1);
        });

        emf.runInTransaction(em -> assertThat(em.find(Shelf.class, saved.getId()).getContents())
                .singleElement().satisfies(doc -> {
                    assertThat(doc).isInstanceOf(active.type());
                    assertThat(doc.getId()).isEqualTo(d1.getId());
                }));
    }
}
