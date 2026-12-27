package dev.aquilacms.cms.types;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.typefixtures.Fixtures;
import com.example.typefixtures.Fixtures.Target;
import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.records.RecordFieldCheck;
import dev.aquilacms.core.AquilaStartupException;
import dev.aquilacms.core.ExtensionInfo;
import dev.aquilacms.core.Model;
import java.math.BigDecimal;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** Pure unit tests (no Spring, no database): the scanner needs only the classes it is given. */
class CmsTypeScannerTest {

    // Stands in for the registry: only Target is a @CmsType that fields may link to.
    private static final Function<Class<?>, Class<? extends Model>> LINKS = c -> c == Target.class ? Target.class : null;

    // Stands in for the bean factory: only Choices is a bean.
    private static final Function<Class<?>, List<String>> BEANS =
            c -> c == Fixtures.Choices.class ? List.of("choices") : List.of();

    // Stands in for the scan of the record classes, which has its own test.
    private static final CmsTypeScanner.Lookups LOOKUPS =
            new CmsTypeScanner.Lookups(LINKS, BEANS, (where, c) -> List.of(c.getSimpleName()));

    private static CmsTypeDescriptor describe(Class<? extends Model> c) {
        return CmsTypeScanner.describe(c, List.of(), LOOKUPS);
    }

    private static CmsFieldDescriptor field(CmsTypeDescriptor d, String name) {
        return d.field(name).orElseThrow(() -> new AssertionError("no field " + name));
    }

    @Test
    void infersEachFieldType() {
        CmsTypeDescriptor d = describe(Fixtures.All.class);

        assertThat(field(d, "text").type()).isEqualTo(CmsFieldType.TEXT);
        assertThat(field(d, "rich").type()).isEqualTo(CmsFieldType.RICH_TEXT);
        assertThat(field(d, "wholeBoxed").type()).isEqualTo(CmsFieldType.NUMBER);
        assertThat(field(d, "wholeBoxed").integer()).isTrue();
        assertThat(field(d, "wholePrimitive").integer()).isTrue();
        assertThat(field(d, "decimal").type()).isEqualTo(CmsFieldType.NUMBER);
        assertThat(field(d, "decimal").integer()).isFalse();
        assertThat(field(d, "decimalPrimitive").integer()).isFalse();
        assertThat(field(d, "flagBoxed").type()).isEqualTo(CmsFieldType.BOOLEAN);
        assertThat(field(d, "flagPrimitive").type()).isEqualTo(CmsFieldType.BOOLEAN);
        assertThat(field(d, "day").type()).isEqualTo(CmsFieldType.DATE);
        assertThat(field(d, "moment").type()).isEqualTo(CmsFieldType.DATE_TIME);
        assertThat(field(d, "color").type()).isEqualTo(CmsFieldType.SELECT);
        assertThat(field(d, "color").enumType()).isEqualTo(Fixtures.Color.class);
        assertThat(field(d, "tags").type()).isEqualTo(CmsFieldType.TAGS);
        assertThat(field(d, "cover").type()).isEqualTo(CmsFieldType.MEDIA);
        assertThat(field(d, "gallery").type()).isEqualTo(CmsFieldType.MEDIA_LIST);
        assertThat(field(d, "one").type()).isEqualTo(CmsFieldType.LINK);
        assertThat(field(d, "one").linkTarget()).isEqualTo(Target.class);
        assertThat(field(d, "many").type()).isEqualTo(CmsFieldType.LINKS);
        assertThat(field(d, "many").linkTarget()).isEqualTo(Target.class);
        assertThat(field(d, "text").isSimple()).isTrue();
        assertThat(field(d, "tags").isSimple()).isFalse();
        assertThat(d.titleField()).isEqualTo("title");
        assertThat(d.apiId()).isEqualTo("fx-all");
    }

    @Test
    void readsConstraints() {
        CmsTypeDescriptor d = describe(Fixtures.Constraints.class);

        assertThat(field(d, "title").required()).isTrue();
        assertThat(field(d, "title").maxLength()).isEqualTo(200);
        assertThat(field(d, "notNull").required()).isTrue();
        assertThat(field(d, "notEmpty").required()).isTrue();
        assertThat(field(d, "plain").required()).isFalse();
        assertThat(field(d, "plain").maxLength()).isNull();
        assertThat(field(d, "bounded").min()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(field(d, "bounded").max()).isEqualByComparingTo(BigDecimal.TEN);
        assertThat(field(d, "decimalBounded").min()).isEqualByComparingTo("0.5");
        assertThat(field(d, "decimalBounded").max()).isEqualByComparingTo("9.5");
    }

    @Test
    void maxLengthFallsBackToTheColumn() {
        CmsTypeDescriptor d = describe(Fixtures.Lengths.class);

        assertThat(field(d, "plain").maxLength()).isEqualTo(255);
        assertThat(field(d, "columnSized").maxLength()).isEqualTo(40);
        assertThat(field(d, "lob").maxLength()).isNull();
        assertThat(field(d, "sizeWins").maxLength()).isEqualTo(10);
        assertThat(field(d, "tags").maxLength()).isNull();
        // A column type the entity spells out itself has no known length: no 255 fallback, unless @Size says.
        assertThat(field(d, "definedColumn").maxLength()).isNull();
        assertThat(field(d, "typeCoded").maxLength()).isNull();
        assertThat(field(d, "typeCodedSized").maxLength()).isEqualTo(5000);
        assertThat(field(d, "lobSized").maxLength()).isEqualTo(8000);
    }

    @Test
    void ordersFields() {
        CmsTypeDescriptor d = describe(Fixtures.Ordered.class);

        // Explicit order first; the rest keep declaration order.
        assertThat(d.fields()).extracting(CmsFieldDescriptor::name)
                .containsExactly("explicitOne", "explicitTwo", "title", "second");
    }

    @Test
    void readsInheritedAnnotations() {
        CmsTypeDescriptor d = describe(Fixtures.Sub.class);

        assertThat(d.apiId()).isEqualTo("fx-inherited");
        assertThat(d.publicApi()).isTrue();
        // Superclass fields come before the subclass's.
        assertThat(d.fields()).extracting(CmsFieldDescriptor::name).containsExactly("title", "extra");
        assertThat(field(d, "title").owner()).isEqualTo(Fixtures.Sub.class);
    }

    @Test
    void extensionFieldsBecomeSection() {
        CmsTypeDescriptor d = CmsTypeScanner.describe(Target.class, List.of(extension(Fixtures.TargetExt.class)), LOOKUPS);

        assertThat(field(d, "seo").owner()).isEqualTo(Fixtures.TargetExt.class);
        assertThat(field(d, "name").owner()).isEqualTo(Target.class);
        assertThat(d.sections()).containsExactly(
                new SectionDescriptor(null, List.of("name")),
                new SectionDescriptor(Fixtures.TargetExt.class, List.of("seo")));
        assertThat(d.extensions()).hasSize(1);
    }

    @Test
    void unannotatedFieldsInvisible() {
        assertThat(describe(Fixtures.All.class).field("internalNote")).isEmpty();
    }

    @Test
    void failures() {
        assertFails(Fixtures.NoTitle.class, "NoTitle", "title");
        assertFails(Fixtures.TwoTitles.class, "TwoTitles", "title");
        assertFails(Fixtures.NumberTitle.class, "NumberTitle.count", "String");
        assertFails(Fixtures.MapField.class, "MapField.data", "Map");
        assertFails(Fixtures.SearchableNumber.class, "SearchableNumber.count", "searchable");
        assertFails(Fixtures.FilterableString.class, "FilterableString.code", "filterable");
        assertFails(Fixtures.RichNumber.class, "RichNumber.count", "RICH_TEXT");
        assertFails(Fixtures.BadLink.class, "BadLink.other", "not a @CmsType");
        assertFails(Fixtures.OneToOneLink.class, "OneToOneLink.other", "@ManyToOne or @ManyToMany");
        assertFails(Fixtures.OneToManyLinks.class, "OneToManyLinks.others", "@ManyToOne or @ManyToMany");
        assertFails(Fixtures.UnorderedGallery.class, "UnorderedGallery.gallery", "@OrderColumn");
        assertFails(Fixtures.NoSetter.class, "NoSetter.code", "getter and setter");
        assertFails(Fixtures.BadApiId.class, "BadApiId", "Not_Url_Safe");
        assertFails(Fixtures.ReservedName.class, "ReservedName.status", "reserved for list queries",
                "rename the Java field");
        assertFails(Fixtures.MisnamedPublication.class, "MisnamedPublication implements Publishable",
                "'publication' of type Publication");
        assertFails(Fixtures.TransientSoftDeletion.class, "TransientSoftDeletion implements SoftDeletable",
                "'softDeletion' of type SoftDeletion");
    }

    @Test
    void optionsOnANonStringFieldIsAStartupError() {
        assertFails(Fixtures.OptionsOnNumber.class, "OptionsOnNumber.count", "must be a String");
    }

    @Test
    void optionsNamingAClassWithNoBeanIsAStartupError() {
        assertFails(Fixtures.OptionsWithoutBean.class, "OptionsWithoutBean.choice",
                Fixtures.UnregisteredChoices.class.getName(), "no bean");
    }

    @Test
    void optionsWithAnExplicitTypeIsAStartupError() {
        assertFails(Fixtures.OptionsWithExplicitType.class, "OptionsWithExplicitType.choice", "type = RICH_TEXT");
    }

    @Test
    void describesListsOfRecords() {
        CmsTypeDescriptor d = describe(Fixtures.WithRecords.class);

        assertThat(field(d, "heroes").type()).isEqualTo(CmsFieldType.REPEATER);
        assertThat(field(d, "heroes").records()).containsExactly("HeroSection");
        assertThat(field(d, "heroes").mixed()).isFalse();
        assertThat(field(d, "heroes").isSimple()).isFalse();
        assertThat(field(d, "sections").mixed()).isTrue();
        assertThat(field(d, "sections").required()).isTrue();
        // The column's length: @Size counts records.
        assertThat(field(d, "sections").maxLength()).isEqualTo(5000);
        assertThat(field(d, "title").records()).isEmpty();
    }

    @Test
    void listOfRecordsWithoutCmsRecordsIsAStartupError() {
        assertFails(Fixtures.ForgotRecords.class, "ForgotRecords.items: add @CmsRecords");
        assertFails(Fixtures.ForgotRecordsAndModel.class, "ForgotRecordsAndModel.items: add @CmsRecords",
                "make NotARecord extend dev.aquilacms.cms.content.RecordModel");
    }

    /** An annotation that already says how the list is stored has its own message; @CmsRecords would be bad advice. */
    @Test
    void aListWithAnotherMappingIsNotToldToAddCmsRecords() {
        for (Class<?> c : List.of(Fixtures.ElementCollectionOfObjects.class, Fixtures.OneToManyOfObjects.class,
                Fixtures.ManyToManyOfObjects.class)) {
            assertThatCode(() -> RecordFieldCheck.check(List.of(c.getName()), c.getClassLoader()))
                    .doesNotThrowAnyException();
        }
        assertFails(Fixtures.ElementCollectionOfObjects.class, "ElementCollectionOfObjects.items: ",
                "an @ElementCollection field must be a List<String>");
        assertFails(Fixtures.OneToManyOfObjects.class, "OneToManyOfObjects.items: ", "must be @ManyToOne or @ManyToMany");
        assertFails(Fixtures.ManyToManyOfObjects.class, "ManyToManyOfObjects.items: ", "which is not a @CmsType");
    }

    @Test
    void cmsRecordsNeedsAListOfOneClass() {
        assertFails(Fixtures.RecordsInASet.class, "RecordsInASet.items: ", "declare the field as List<X>");
        assertFails(Fixtures.RecordsOfAWildcard.class, "RecordsOfAWildcard.items: ", "declare the field as List<X>");
    }

    @Test
    void listOfRecordsNeedsAColumnLength() {
        assertFails(Fixtures.RecordsWithoutColumn.class, "RecordsWithoutColumn.items: ", "add @Column(length = N)");
        assertFails(Fixtures.RecordsInALob.class, "RecordsInALob.items: ", "add @Column(length = N)");
        assertFails(Fixtures.RecordsInADefinedColumn.class, "RecordsInADefinedColumn.items: ",
                "add @Column(length = N)");
    }

    @Test
    void listOfRecordsCannotBeTitleListedSearchedOrFiltered() {
        assertFails(Fixtures.TitleRecords.class, "TitleRecords.items: title is not available on a list of records");
        assertFails(Fixtures.ListedRecords.class, "ListedRecords.items: listed is not available on a list");
        assertFails(Fixtures.SearchableRecords.class, "SearchableRecords.items: searchable is not available on a list");
        assertFails(Fixtures.FilterableRecords.class, "FilterableRecords.items: filterable is not available on a list");
    }

    @Test
    void capabilityFieldsMayBeInherited() {
        CmsTypeDescriptor d = describe(Fixtures.WellNamedCapabilities.class);

        assertThat(d.publishable()).isTrue();
        assertThat(d.softDeletable()).isTrue();
    }

    @Test
    void extensionFailures() {
        assertThatThrownBy(() -> CmsTypeScanner.describe(Target.class, List.of(extension(Fixtures.ClashingExt.class)), LOOKUPS))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining("ClashingExt.name");
        assertThatThrownBy(() -> CmsTypeScanner.describe(Target.class,
                List.of(extension(Fixtures.TargetExt.class), extension(Fixtures.SecondExt.class)), LOOKUPS))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining("SecondExt.seo");
        assertThatThrownBy(() -> CmsTypeScanner.describe(Target.class, List.of(extension(Fixtures.TypedExt.class)), LOOKUPS))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining("TypedExt").hasMessageContaining("@CmsType");
        assertThatThrownBy(() -> CmsTypeScanner.describe(Target.class, List.of(extension(Fixtures.ReservedExt.class)), LOOKUPS))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContainingAll("ReservedExt.limit", "reserved for list queries");
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void notAModelFails() {
        Class raw = Fixtures.NotAModel.class;
        assertThatThrownBy(() -> CmsTypeScanner.describe(raw, List.of(), LOOKUPS))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContaining("NotAModel").hasMessageContaining("Model");
    }

    private static void assertFails(Class<? extends Model> c, String... messageParts) {
        assertThatThrownBy(() -> describe(c)).isInstanceOf(AquilaStartupException.class)
                .hasMessageContainingAll(messageParts);
    }

    // The target field isn't read by the scanner, so null is fine here.
    private static ExtensionInfo extension(Class<? extends Model> ext) {
        return new ExtensionInfo(ext, Target.class, null, 0);
    }
}
