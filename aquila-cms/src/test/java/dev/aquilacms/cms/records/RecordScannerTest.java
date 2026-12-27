package dev.aquilacms.cms.records;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.testhost.content.TestAuthorLink;
import com.example.typefixtures.Fixtures;
import com.example.typefixtures.Fixtures.Target;
import dev.aquilacms.cms.content.CmsFieldType;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import dev.aquilacms.core.AquilaStartupException;
import dev.aquilacms.core.Model;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * Finding, naming and describing record classes, without Spring or a database. Mistakes on the entity's own field are
 * in CmsTypeScannerTest; what a developer sees when the application starts is in RecordStartupIT.
 */
class RecordScannerTest {

    private static final String WHERE = "Owner.items";

    // Stands in for the classpath scan: the classes in "the application's packages".
    private static final List<Class<?>> IN_PACKAGES = List.of(Fixtures.HeroSection.class,
            Fixtures.ImageGallerySection.class, Fixtures.PinnedSection.class, Fixtures.StrayMember.class);
    private static final Function<Class<?>, List<Class<?>>> SUBCLASSES =
            base -> IN_PACKAGES.stream().filter(base::isAssignableFrom).toList();
    private static final Function<Class<?>, Class<? extends Model>> LINKS = c -> c == Target.class ? Target.class : null;
    private static final Function<Class<?>, List<String>> BEANS =
            c -> c == Fixtures.Choices.class ? List.of("choices") : List.of();

    private static RecordScanner.Result scan(Class<?> elementType, Class<?>... listed) {
        return RecordScanner.scan(Map.of(WHERE, elementType), List.of(listed), SUBCLASSES, LINKS, BEANS);
    }

    private static RecordDescriptor describe(Class<?> recordClass) {
        return scan(recordClass).records().stream().filter(r -> r.recordClass() == recordClass).findFirst().orElseThrow();
    }

    private static void assertFails(Class<?> elementType, String... messageParts) {
        assertThatThrownBy(() -> scan(elementType)).isInstanceOf(AquilaStartupException.class)
                .hasMessageContainingAll(messageParts);
    }

    // ---- names -------------------------------------------------------------------------------------------------

    @Test
    void namesComeFromTheClassNameWithoutTheBasesSuffix() {
        RecordScanner.Result found = scan(Fixtures.Section.class);

        assertThat(found.records()).extracting(RecordDescriptor::name).containsExactly("hero", "image-gallery", "x");
        assertThat(found.namesByElementType()).containsEntry(Fixtures.Section.class, List.of("hero", "image-gallery", "x"));
        assertThat(describe(TestAuthorLink.class).name()).isEqualTo("test-author-link");
    }

    @Test
    void labelFallbackIsTheClassNameInWords() {
        assertThat(scan(Fixtures.Section.class).records()).extracting(RecordDescriptor::labelFallback)
                .containsExactly("Hero", "Image gallery", "Pinned");
    }

    @Test
    void listedClassesJoinTheirBase() {
        RecordScanner.Result found = RecordScanner.scan(Map.of(WHERE, Fixtures.Section.class),
                List.of(Fixtures.HeroSection.class, Fixtures.Tree.class), base -> List.of(), LINKS, BEANS);

        assertThat(found.namesByElementType().get(Fixtures.Section.class)).containsExactly("hero");
        // Listed, so known, although no list may hold it.
        assertThat(found.records()).extracting(RecordDescriptor::name).containsExactly("hero", "tree");
    }

    @Test
    void sameNameTwice() {
        assertThatThrownBy(() -> scan(Fixtures.HeroSection.class, Fixtures.Hero.class))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContainingAll("'hero'", "Fixtures$HeroSection", "Fixtures$Hero ", "@CmsRecord(name = ...)");
    }

    @Test
    void blankName() {
        assertFails(Fixtures.BlankName.class, "Fixtures$BlankName", "@CmsRecord(name = ...) must not be blank");
    }

    // ---- fields ------------------------------------------------------------------------------------------------

    @Test
    void infersEachKind() {
        RecordDescriptor d = describe(Fixtures.AllKinds.class);

        assertThat(d.field("text").type()).isEqualTo(CmsFieldType.TEXT);
        assertThat(d.field("longText").type()).isEqualTo(CmsFieldType.LONG_TEXT);
        assertThat(d.field("rich").type()).isEqualTo(CmsFieldType.RICH_TEXT);
        assertThat(d.field("whole").type()).isEqualTo(CmsFieldType.NUMBER);
        assertThat(d.field("whole").integer()).isTrue();
        assertThat(d.field("wholePrimitive").integer()).isTrue();
        assertThat(d.field("decimal").type()).isEqualTo(CmsFieldType.NUMBER);
        assertThat(d.field("decimal").integer()).isFalse();
        assertThat(d.field("floating").type()).isEqualTo(CmsFieldType.NUMBER);
        assertThat(d.field("flag").type()).isEqualTo(CmsFieldType.BOOLEAN);
        assertThat(d.field("day").type()).isEqualTo(CmsFieldType.DATE);
        assertThat(d.field("moment").type()).isEqualTo(CmsFieldType.DATE_TIME);
        assertThat(d.field("color").type()).isEqualTo(CmsFieldType.SELECT);
        assertThat(d.field("color").enumType()).isEqualTo(Fixtures.Color.class);
        assertThat(d.field("choice").type()).isEqualTo(CmsFieldType.SELECT);
        assertThat(d.field("choice").optionsSource()).isEqualTo(Fixtures.Choices.class);
        assertThat(d.field("tags").type()).isEqualTo(CmsFieldType.TAGS);
        assertThat(d.field("cover").type()).isEqualTo(CmsFieldType.MEDIA);
        assertThat(d.field("gallery").type()).isEqualTo(CmsFieldType.MEDIA_LIST);
        assertThat(d.field("one").type()).isEqualTo(CmsFieldType.LINK);
        assertThat(d.field("one").linkTarget()).isEqualTo(Target.class);
        assertThat(d.field("many").type()).isEqualTo(CmsFieldType.LINKS);
        assertThat(d.field("many").linkTarget()).isEqualTo(Target.class);
        assertThat(d.field("plainList").type()).isEqualTo(CmsFieldType.REPEATER);
        assertThat(d.field("plainList").records()).containsExactly("hero");
        assertThat(d.field("plainList").mixed()).isFalse();
        assertThat(d.field("mixedList").type()).isEqualTo(CmsFieldType.REPEATER);
        assertThat(d.field("mixedList").records()).containsExactly("hero", "image-gallery", "x");
        assertThat(d.field("mixedList").mixed()).isTrue();
    }

    @Test
    void readsConstraintsAndKnowsNoColumn() {
        RecordDescriptor d = describe(Fixtures.AllKinds.class);

        assertThat(d.field("limited").required()).isTrue();
        assertThat(d.field("limited").maxLength()).isEqualTo(80);
        assertThat(d.field("text").maxLength()).isNull(); // an entity's String would have its column's 255
        assertThat(d.field("limited").owner()).isEqualTo(Fixtures.AllKinds.class);
    }

    @Test
    void inheritedFieldsBelongToTheRecordClass() {
        RecordDescriptor d = describe(Fixtures.HeroSection.class);

        assertThat(d.fields()).extracting(CmsFieldDescriptor::name).containsExactly("anchor", "heading");
        assertThat(d.field("anchor").owner()).isEqualTo(Fixtures.HeroSection.class);
    }

    @Test
    void aRecordClassMayContainItself() {
        assertThat(describe(Fixtures.Tree.class).field("children").records()).containsExactly("tree");
    }

    // ---- startup errors ----------------------------------------------------------------------------------------

    @Test
    void abstractElementTypeWithoutCmsRecordBase() {
        assertFails(Fixtures.UnmarkedBase.class, WHERE + ": ", "Fixtures$UnmarkedBase is abstract",
                "add @CmsRecordBase to it");
        assertFails(Fixtures.UnmarkedInterface.class, WHERE + ": ", "Fixtures$UnmarkedInterface is an interface",
                "add @CmsRecordBase to it");
        assertFails(Fixtures.RecordHoldingUnmarkedBase.class, "Fixtures$RecordHoldingUnmarkedBase.items: ",
                "add @CmsRecordBase to it");
    }

    @Test
    void baseWithoutRecordClasses() {
        assertFails(Fixtures.ChildlessBase.class, WHERE + ": ", "no record class extends", "Fixtures$ChildlessBase",
                "could never hold anything", "@SpringBootApplication", "CmsRecordClasses");
    }

    @Test
    void recordClassThatDoesNotExtendRecordModel() {
        assertFails(Fixtures.NotARecord.class, WHERE + ": ", "Fixtures$NotARecord", "does not extend",
                "dev.aquilacms.cms.content.RecordModel", "make it extend");
        assertFails(Fixtures.InterfaceBase.class, WHERE + ": ", "Fixtures$StrayMember", "make it extend");
        assertFails(String.class, WHERE + ": ", "java.lang.String", "does not extend");
    }

    @Test
    void recordClassWithoutAPublicNoArgumentConstructor() {
        assertFails(Fixtures.NoDefaultConstructor.class, WHERE + ": ", "Fixtures$NoDefaultConstructor",
                "needs a public constructor without arguments");
        assertFails(Fixtures.HiddenConstructor.class, WHERE + ": ", "Fixtures$HiddenConstructor",
                "needs a public constructor without arguments");
    }

    @Test
    void listedClassThatIsAbstract() {
        assertThatThrownBy(() -> scan(Fixtures.HeroSection.class, Fixtures.UnmarkedBase.class))
                .isInstanceOf(AquilaStartupException.class)
                .hasMessageContainingAll("CmsRecordClasses: ", "Fixtures$UnmarkedBase is abstract", "must be concrete");
    }

    @Test
    void fieldWithoutASetterOrWithAReservedName() {
        assertFails(Fixtures.RecordNoSetter.class, "Fixtures$RecordNoSetter.code: ", "public getter and setter");
        assertFails(Fixtures.UnderscoreName.class, "Fixtures$UnderscoreName._code: ", "reserved", "(_type, _id, _refs)",
                "rename the Java field");
    }

    @Test
    void persistenceAnnotationInARecordClass() {
        assertFails(Fixtures.RecordWithColumn.class, "Fixtures$RecordWithColumn.code: @Column",
                "a record is not an entity", "MediaRef", "LinkRef");
        assertFails(Fixtures.RecordWithRelation.class, "Fixtures$RecordWithRelation.other: @ManyToOne",
                "a record is not an entity", "MediaRef", "LinkRef");
        assertFails(Fixtures.RecordEntity.class, "Fixtures$RecordEntity: @Entity", "a record is not an entity");
    }

    @Test
    void linkToSomethingThatIsNotAContentType() {
        assertFails(Fixtures.BadLinkRef.class, "Fixtures$BadLinkRef.other: ", "Fixtures$Unmanaged", "not a @CmsType");
        assertFails(Fixtures.RawLinkRef.class, "Fixtures$RawLinkRef.other: ", "LinkRef<X>", "@CmsType");
        assertFails(Fixtures.RawLinkRefs.class, "Fixtures$RawLinkRefs.others: ", "LinkRef<X>", "@CmsType");
    }

    @Test
    void anyOtherTypeCannotBeMapped() {
        assertFails(Fixtures.RecordHoldingMap.class, "Fixtures$RecordHoldingMap.data: ",
                "cannot map a field of type", "java.util.Map");
    }

    /** What works on an entity, with an association, has a counterpart of its own in a record. */
    @Test
    void entityInARecordClass() {
        assertFails(Fixtures.RecordHoldingEntity.class, "Fixtures$RecordHoldingEntity.other: ",
                "can't hold the entity Target", "declare the field as LinkRef<Target>");
        assertFails(Fixtures.RecordHoldingEntities.class, "Fixtures$RecordHoldingEntities.others: ",
                "can't hold the entity Target", "declare the field as List<LinkRef<Target>>");
        assertFails(Fixtures.RecordHoldingEntitiesAsRecords.class, "RecordHoldingEntitiesAsRecords.others: ",
                "declare the field as List<LinkRef<Target>>");
        assertFails(Fixtures.RecordHoldingAsset.class, "Fixtures$RecordHoldingAsset.image: ",
                "can't hold the entity MediaAsset", "declare the field as MediaRef");
        assertFails(Fixtures.RecordHoldingAssets.class, "Fixtures$RecordHoldingAssets.images: ",
                "can't hold the entity MediaAsset", "declare the field as List<MediaRef>");
    }

    /** It would lose its value at the next save, without a word. */
    @Test
    void fieldThatWouldNotBeStored() {
        assertFails(Fixtures.RecordWithPlainField.class, "Fixtures$RecordWithPlainField.note: ", "would not be stored",
                "add @CmsField", "transient");
        // Named by the class that declares it, which is where to mend it.
        assertFails(Fixtures.InheritsPlainField.class, "Fixtures$BaseWithPlainField.note: ", "add @CmsField",
                "transient");
    }

    @Test
    void transientAndStaticFieldsAreLeftAlone() {
        assertThat(describe(Fixtures.RecordWithUnstoredFields.class).fields()).extracting(CmsFieldDescriptor::name)
                .containsExactly("code");
    }

    @Test
    void flagsOfTheItemListAreNotAvailableInsideARecord() {
        assertFails(Fixtures.RecordTitle.class, "Fixtures$RecordTitle.code: title is not available inside a record");
        assertFails(Fixtures.RecordListed.class, "RecordListed.code: listed is not available inside a record");
        assertFails(Fixtures.RecordSearchable.class, "RecordSearchable.code: searchable is not available inside");
        assertFails(Fixtures.RecordFilterable.class, "RecordFilterable.code: filterable is not available inside");
    }
}
