package dev.aquilacms.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.coreapp.plain.Widget;
import com.example.coreapp.plain.WidgetNotes;
import com.example.coreapp.plain.PlainApp;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(classes = PlainApp.class)
class EntityRegistryIT {

    @Autowired
    EntityRegistry registry;

    @PersistenceContext
    EntityManager em;

    @Autowired
    TransactionTemplate tx;

    private Widget persistWidget() {
        Widget w = new Widget();
        w.setName("w");
        tx.executeWithoutResult(s -> em.persist(w));
        return w;
    }

    @Test
    void extensionOfFindsRow() {
        Widget w = persistWidget();
        tx.executeWithoutResult(s -> {
            WidgetNotes n = new WidgetNotes();
            n.setTarget(em.getReference(Widget.class, w.getId()));
            n.setNotes("hello");
            em.persist(n);
        });

        var found = tx.execute(s -> registry.extensionOf(w, WidgetNotes.class).map(WidgetNotes::getNotes));

        assertThat(found).contains("hello");
        assertThat(registry.extensionsOf(Widget.class)).singleElement()
                .satisfies(i -> assertThat(i.extensionClass()).isEqualTo(WidgetNotes.class));
    }

    @Test
    void extensionOfEmptyWhenNoRow() {
        Widget w = persistWidget();

        var found = tx.execute(s -> registry.extensionOf(w, WidgetNotes.class));

        assertThat(found).isEmpty();
    }

    @Test
    void modelEntitiesExcludesExtensions() {
        assertThat(registry.modelEntities()).contains(Widget.class).doesNotContain(WidgetNotes.class);
        assertThat(registry.isExtension(WidgetNotes.class)).isTrue();
        assertThat(registry.isExtension(Widget.class)).isFalse();
    }
}
