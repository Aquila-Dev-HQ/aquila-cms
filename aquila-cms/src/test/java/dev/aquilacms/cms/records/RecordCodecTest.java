package dev.aquilacms.cms.records;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.testhost.content.TestAuthor;
import com.example.testhost.content.TestAuthorLink;
import com.example.testhost.content.TestGallerySection;
import com.example.testhost.content.TestSection;
import com.example.testhost.content.TestTextSection;
import com.example.testhost.content.TestTone;
import com.example.typefixtures.Fixtures;
import com.example.typefixtures.Fixtures.AllKinds;
import com.example.typefixtures.Fixtures.Color;
import com.example.typefixtures.Fixtures.HeroSection;
import com.example.typefixtures.Fixtures.ImageGallerySection;
import com.example.typefixtures.Fixtures.Section;
import com.example.typefixtures.Fixtures.Tree;
import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.LinkRef;
import dev.aquilacms.cms.content.MediaRef;
import dev.aquilacms.cms.content.RecordModel;
import dev.aquilacms.cms.support.Records;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * The JSON side of record storage, without a database: every kind of field, mixed and nested lists, and data that is
 * older than the class. {@code OutputCaptureExtension} hands a test what was logged, for the warnings.
 */
@ExtendWith(OutputCaptureExtension.class)
class RecordCodecTest {

    // AllKinds and Tree are lists of one class; Section and TestSection are mixed.
    private static final Map<Class<?>, List<Class<?>>> SUBCLASSES = Map.of(
            Section.class, List.of(HeroSection.class, ImageGallerySection.class),
            TestSection.class, List.of(TestTextSection.class, TestGallerySection.class));
    private final CmsRecordRegistry registry = new CmsRecordRegistry(RecordScanner.scan(
            Map.of("Owner.kinds", AllKinds.class, "Owner.trees", Tree.class, "Owner.sections", TestSection.class),
            List.of(), SUBCLASSES::get,
            c -> c == TestAuthor.class ? TestAuthor.class : Fixtures.Target.class, c -> List.of("choices")));
    private final RecordCodec sections = new RecordCodec(() -> registry);

    private final RecordCodec codec = new RecordCodec(() -> Records.of(Offer.class));

    /** Fields of a superclass are fields of the record too, and come first. */
    public abstract static class Priced extends RecordModel {
        @CmsField private BigDecimal price;

        public BigDecimal getPrice() { return price; }
        public void setPrice(BigDecimal price) { this.price = price; }
    }

    public static class Offer extends Priced {
        @CmsField private Long stock;
        @CmsField private int position = 7;
        @CmsField private Double weight;
        @CmsField private boolean open;
        private transient String internal = "not stored";

        public Long getStock() { return stock; }
        public void setStock(Long stock) { this.stock = stock; }
        public int getPosition() { return position; }
        public void setPosition(int position) { this.position = position; }
        public Double getWeight() { return weight; }
        public void setWeight(Double weight) { this.weight = weight; }
        public boolean isOpen() { return open; }
        public void setOpen(boolean open) { this.open = open; }
        public String getInternal() { return internal; }
        public void setInternal(String internal) { this.internal = internal; }
    }

    @Test
    void numbersAndBooleansKeepTheirExactValue() {
        Offer offer = new Offer();
        offer.setPrice(new BigDecimal("12345678901234567890.10")); // more digits than a double holds
        offer.setStock(9_007_199_254_740_993L);
        offer.setPosition(3);
        offer.setWeight(0.1);
        offer.setOpen(true);

        String json = codec.encode(List.of(offer));
        Offer back = codec.decode(json, Offer.class).getFirst();

        assertThat(json).isEqualTo("[{\"_type\":\"offer\",\"_id\":\"" + offer.getRecordId() + "\","
                + "\"price\":12345678901234567890.10,\"stock\":9007199254740993,\"position\":3,\"weight\":0.1,"
                + "\"open\":true}]");
        assertThat(back.getPrice()).isEqualTo(new BigDecimal("12345678901234567890.10"));
        assertThat(back.getStock()).isEqualTo(9_007_199_254_740_993L);
        assertThat(codec.encode(List.of(back))).isEqualTo(json);
    }

    @Test
    void aFieldTheStoredRecordLacksKeepsItsDefault() {
        Offer back = codec.decode("[{\"_type\":\"offer\",\"_id\":\"abc\",\"gone\":1,\"stock\":null}]", Offer.class)
                .getFirst();

        assertThat(back.getRecordId()).isEqualTo("abc");
        assertThat(back.getPosition()).isEqualTo(7);
        assertThat(back.getStock()).isNull();
    }

    /** Java's own word for "not part of the stored data"; JPA leaves such a field out of the table too. */
    @Test
    void aTransientFieldIsNeitherWrittenNorRead() {
        Offer offer = new Offer();
        offer.setInternal("computed");

        String json = codec.encode(List.of(offer));
        RecordList<Offer> back = codec.decode(json, Offer.class);

        assertThat(json).doesNotContain("internal", "computed");
        assertThat(back.unread()).isEmpty();
        assertThat(back.getFirst().getInternal()).isEqualTo("not stored"); // what the class itself starts with
        // From when the field was still a @CmsField.
        back = codec.decode(json.replace("}", ",\"internal\":\"old\"}"), Offer.class);
        assertThat(back.getFirst().getInternal()).isEqualTo("not stored");
        assertThat(codec.encode(back)).isEqualTo(json);
    }

    // ---- every kind -------------------------------------------------------------------------------------------

    @Test
    void everyKindIsStoredInTheRequestShapeAndComesBack() {
        AllKinds all = new AllKinds();
        all.setText("plain \"é\"");
        all.setLongText("two\nlines");
        all.setRich("<p>rich</p>");
        all.setWhole(5);
        all.setWholePrimitive(9_007_199_254_740_993L);
        all.setDecimal(new BigDecimal("1.50"));
        all.setFloating(1.0E10);
        all.setFlag(true);
        all.setDay(LocalDate.of(2026, 12, 26));
        all.setMoment(Instant.parse("2026-12-26T10:15:30.123456Z"));
        all.setColor(Color.BLUE);
        all.setChoice("a");
        all.setTags(List.of("one", "two"));
        all.setCover(new MediaRef(12));
        all.setGallery(List.of(new MediaRef(3), new MediaRef(1)));
        all.setOne(new LinkRef<>(7));
        all.setMany(List.of(new LinkRef<>(9), new LinkRef<>(8)));
        HeroSection hero = hero("Plain");
        all.setPlainList(List.of(hero));
        ImageGallerySection images = new ImageGallerySection();
        images.setImages(List.of(new MediaRef(4)));
        all.setMixedList(List.of(images, hero("Mixed")));

        String json = sections.encode(List.of(all));
        AllKinds back = sections.decode(json, AllKinds.class).getFirst();

        assertThat(json).contains("\"whole\":5,\"wholePrimitive\":9007199254740993,\"decimal\":1.50,",
                "\"flag\":true,\"day\":\"2026-12-26\",\"moment\":\"2026-12-26T10:15:30.123456Z\","
                        + "\"color\":\"BLUE\",\"choice\":\"a\",\"tags\":[\"one\",\"two\"],"
                        + "\"cover\":12,\"gallery\":[3,1],\"one\":7,\"many\":[9,8],",
                "\"plainList\":[{\"_type\":\"hero\",\"_id\":\"" + hero.getRecordId() + "\",\"anchor\":null,"
                        + "\"heading\":\"Plain\"}]",
                "\"mixedList\":[{\"_type\":\"image-gallery\",");
        assertThat(back).usingRecursiveComparison().isEqualTo(all);
        assertThat(back.getMixedList()).hasExactlyElementsOfTypes(ImageGallerySection.class, HeroSection.class);
        assertThat(sections.encode(List.of(back))).isEqualTo(json);
    }

    /** A null list and an empty one are the same to a reader, so they are stored the same. */
    @Test
    void nothingFilledIn() {
        String json = sections.encode(List.of(new AllKinds()));
        AllKinds back = sections.decode(json, AllKinds.class).getFirst();

        assertThat(json).contains("\"text\":null", "\"color\":null", "\"tags\":[]", "\"cover\":null", "\"many\":[]",
                "\"mixedList\":[]");
        assertThat(back.getText()).isNull();
        assertThat(back.getCover()).isNull();
        assertThat(back.getTags()).isEmpty();
        assertThat(back.getMixedList()).isEmpty();
        assertThat(sections.encode(List.of(back))).isEqualTo(json);
    }

    /** The field was an {@code Integer} and is now an {@code int}, which can't be null. */
    @Test
    void aStoredNullLeavesAPrimitiveAtItsDefault() {
        List<Offer> back = codec.decode("[{\"_type\":\"offer\",\"_id\":\"a\",\"position\":null,\"open\":null}]",
                Offer.class);

        assertThat(back).hasSize(1);
        assertThat(back.getFirst().getPosition()).isEqualTo(7);
        assertThat(back.getFirst().isOpen()).isFalse();
    }

    @Test
    void aNumberJsonCannotHoldIsRefusedWhenWritten() {
        Offer offer = new Offer();
        offer.setWeight(Double.NaN);

        assertThatThrownBy(() -> codec.encode(List.of(offer))).isInstanceOf(NumberFormatException.class);
    }

    // ---- lists of several classes, and lists inside records -----------------------------------------------------

    @Test
    void aMixedListKeepsEachRecordsClass() {
        String json = array(TEXT, GALLERY, TEXT);

        RecordList<TestSection> back = sections.decode(json, TestSection.class);

        assertThat(back).hasExactlyElementsOfTypes(TestTextSection.class, TestGallerySection.class,
                TestTextSection.class);
        assertThat(back.unread()).isEmpty();
        assertThat(((TestTextSection) back.getFirst()).getTone()).isEqualTo(TestTone.LOUD);
        assertThat(((TestGallerySection) back.get(1)).getLinks()).extracting(TestAuthorLink::getLabel)
                .containsExactly("Site");
        assertThat(sections.encode(back)).isEqualTo(json);
    }

    @Test
    void aRecordMayContainRecordsOfItsOwnClass() {
        Tree leaf = tree("leaf");
        Tree root = tree("root", tree("branch", leaf), tree("other"));

        String json = sections.encode(List.of(root));
        Tree back = sections.decode(json, Tree.class).getFirst();

        assertThat(back.getChildren()).extracting(Tree::getLabel).containsExactly("branch", "other");
        Tree backLeaf = back.getChildren().getFirst().getChildren().getFirst();
        assertThat(backLeaf.getLabel()).isEqualTo("leaf");
        assertThat(backLeaf.getRecordId()).isEqualTo(leaf.getRecordId());
        assertThat(sections.encode(List.of(back))).isEqualTo(json);
    }

    @Test
    void keysThatAreNotFieldsAreDropped() {
        RecordList<TestSection> back = sections.decode(array(TEXT.replace("}", ",\"removed\":1}")), TestSection.class);

        assertThat(back).hasSize(1);
        assertThat(sections.encode(back)).isEqualTo(array(TEXT));
    }

    /** In a list of one class there is no doubt which it is. */
    @Test
    void aMissingTypeIsOnlyUnderstoodInAListOfOneClass() {
        assertThat(sections.decode("[{\"_id\":\"a\",\"label\":\"x\"}]", Tree.class)).extracting(Tree::getLabel)
                .containsExactly("x");

        String json = "[{\"_id\":\"a\",\"heading\":\"x\"}]";
        RecordList<TestSection> mixed = sections.decode(json, TestSection.class);
        assertThat(mixed).isEmpty();
        assertThat(mixed.unread().getFirst().type()).isNull();
        assertThat(mixed.unread().getFirst().reason()).startsWith("_type: ");
        assertThat(sections.encode(mixed)).isEqualTo(json);
    }

    /** Only something other than the CMS can have written it. Dropping it silently would lose it at the next save. */
    @ParameterizedTest
    @ValueSource(strings = {"{\"_type\":\"offer\"}", "[1]", "[null]", "null", "\"text\"", "[{\"_type\":", ""})
    void aColumnWithoutAListOfRecordsIsAnErrorThatSaysSo(String stored) {
        assertThatThrownBy(() -> codec.decode(stored, Offer.class)).isInstanceOf(IllegalStateException.class)
                .hasMessageContainingAll(Offer.class.getName(), "the column does not hold a list of records");
    }

    // ---- records that cannot be read ----------------------------------------------------------------------------

    @Test
    void unknownTypeRidesAlong() {
        String json = array(TEXT, GONE, GALLERY);

        RecordList<TestSection> back = sections.decode(json, TestSection.class);

        assertThat(back).hasExactlyElementsOfTypes(TestTextSection.class, TestGallerySection.class);
        RawRecord gone = back.unread().getFirst();
        assertThat(back.unread()).hasSize(1);
        assertThat(RecordList.withUnread(back)).containsExactly(back.get(0), gone, back.get(1));
        assertThat(gone.type()).isEqualTo("gone");
        assertThat(gone.id()).isEqualTo("g1");
        assertThat(gone.reason()).isNull();
        assertThat(gone.raw()).containsEntry("title", "Kept").containsKeys("_type", "_id", "_refs", "nothing");
        assertThat(sections.encode(back)).isEqualTo(json);
    }

    /** The class exists, but not among those this list may hold: {@code tree} is not a {@code TestSection}. */
    @Test
    void aTypeOfAnotherListRidesAlong() {
        String json = array("{\"_type\":\"tree\",\"_id\":\"t\",\"label\":\"x\",\"children\":[]}");

        RecordList<TestSection> back = sections.decode(json, TestSection.class);

        assertThat(back).isEmpty();
        assertThat(back.unread()).extracting(RawRecord::type).containsExactly("tree");
        assertThat(sections.encode(back)).isEqualTo(json);
    }

    @Test
    void unreadableRidesAlong(CapturedOutput output) {
        String shouting = TEXT.replace("LOUD", "SHOUTING");
        String json = array(TEXT, shouting, GALLERY, shouting);

        RecordList<TestSection> back = sections.decode(json, TestSection.class);

        assertThat(back).hasExactlyElementsOfTypes(TestTextSection.class, TestGallerySection.class);
        assertThat(back.unread()).hasSize(2);
        assertThat(back.unread().getFirst().type()).isEqualTo("text");
        assertThat(back.unread().getFirst().reason()).isEqualTo("tone: 'SHOUTING' is not one of CALM, LOUD");
        assertThat(sections.encode(back)).isEqualTo(json);
        sections.decode(json, TestSection.class);
        // Once per class and field, not once per record or per load.
        assertThat(output.getOut()).containsOnlyOnce("WARN").contains(TestTextSection.class.getName() + ".tone");
    }

    /** What a changed Java type does to stored values: read only if nothing of the value would be lost. */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '`', value = {
            "text, 5", "whole, \"5\"", "whole, 1.5", "whole, 3000000000", "wholePrimitive, true", "decimal, \"x\"",
            "floating, 0.12345678901234567890", "floating, 1e999", "flag, 1", "day, \"26 December\"", "moment, \"soon\"",
            "color, 0", "choice, false", "tags, \"one\"", "tags, `[\"one\",2]`", "cover, \"12\"", "gallery, 3",
            "one, 1.5", "many, `[\"x\"]`", "plainList, `{\"_type\":\"hero\"}`", "mixedList, `[\"x\"]`"})
    void aValueThatDoesNotFitMakesTheRecordUnreadable(String field, String value) {
        registry.isFirstUnreadable(AllKinds.class.getName() + "." + field); // so that it isn't logged
        String stored = "\"" + field + "\":" + value;

        RecordList<AllKinds> back = sections.decode("[{\"_type\":\"all-kinds\",\"_id\":\"a\"," + stored + "}]",
                AllKinds.class);

        assertThat(back).isEmpty();
        assertThat(back.unread()).singleElement().satisfies(r -> assertThat(r.reason()).startsWith(field + ": "));
        assertThat(back.unread().getFirst().raw()).containsOnlyKeys("_type", "_id", field);
    }

    /** A setter with a rule of its own must not make the item unloadable either. */
    public static class Picky extends RecordModel {
        @CmsField private String code;

        public String getCode() { return code; }
        public void setCode(String code) {
            if (code.length() > 3) {
                throw new IllegalArgumentException("at most 3 characters");
            }
            this.code = code;
        }
    }

    @Test
    void aValueTheSetterRefusesMakesTheRecordUnreadable(CapturedOutput output) {
        RecordCodec picky = new RecordCodec(() -> Records.of(Picky.class));

        RecordList<Picky> back = picky.decode("[{\"_type\":\"picky\",\"_id\":\"a\",\"code\":\"long\"}]", Picky.class);

        assertThat(back).isEmpty();
        assertThat(back.unread().getFirst().reason()).isEqualTo("code: at most 3 characters");
        assertThat(output).contains(Picky.class.getName() + ".code");
    }

    /** Only the nested record is out of sight; the one around it is read as usual and carries it. */
    @Test
    void aNestedRecordThatCannotBeReadRidesAlongInItsOwnList(CapturedOutput output) {
        String badLink = "{\"_type\":\"test-author-link\",\"_id\":\"l0\",\"label\":5,\"url\":null}";
        String json = array(GALLERY.replace("[{", "[" + GONE + "," + badLink + ",{"));

        RecordList<TestSection> back = sections.decode(json, TestSection.class);

        assertThat(back.unread()).isEmpty();
        List<TestAuthorLink> links = ((TestGallerySection) back.getFirst()).getLinks();
        assertThat(links).extracting(TestAuthorLink::getLabel).containsExactly("Site");
        assertThat(((RecordList<?>) links).unread()).extracting(RawRecord::type)
                .containsExactly("gone", "test-author-link");
        assertThat(sections.encode(back)).isEqualTo(json);
        assertThat(output).contains(TestAuthorLink.class.getName() + ".label");
    }

    /** A common habit: the record keeps its own copy of the list it is given. The copy has no unread records. */
    public static class CopyingSetter extends RecordModel {
        @CmsField private String title;
        @CmsField private List<Offer> offers = new ArrayList<>();

        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }
        public List<Offer> getOffers() { return offers; }
        public void setOffers(List<Offer> offers) { this.offers = new ArrayList<>(offers); }
    }

    /** The same habit in the getter. */
    public static class CopyingGetter extends RecordModel {
        @CmsField private String title;
        @CmsField private List<Offer> offers = new ArrayList<>();

        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }
        public List<Offer> getOffers() { return List.copyOf(offers); }
        public void setOffers(List<Offer> offers) { this.offers = offers; }
    }

    /** The unread record can't ride along in a list that is copied, so the record around it is kept whole instead. */
    @ParameterizedTest
    @ValueSource(classes = {CopyingSetter.class, CopyingGetter.class})
    void aNestedUnreadRecordSurvivesInAClassThatCopiesItsList(Class<? extends RecordModel> type,
            CapturedOutput output) {
        CmsRecordRegistry one = Records.of(type);
        RecordCodec copying = new RecordCodec(() -> one);
        String start = "{\"_type\":\"" + one.forClass(type).name() + "\",\"_id\":";
        String offer = "{\"_type\":\"offer\",\"_id\":\"o1\",\"price\":1.50,\"stock\":2,\"position\":3,\"weight\":0.5,"
                + "\"open\":true}";
        String readable = start + "\"a\",\"title\":\"x\",\"offers\":[" + offer + "]}";
        String json = array(readable, start + "\"b\",\"title\":\"y\",\"offers\":[" + offer + "," + GONE + "]}");

        RecordList<? extends RecordModel> back = copying.decode(json, type);

        assertThat(back).extracting(RecordModel::getRecordId).containsExactly("a"); // copying alone does no harm
        assertThat(back.unread()).singleElement().satisfies(r -> {
            assertThat(r.id()).isEqualTo("b");
            assertThat(r.reason()).startsWith("offers: ").contains("getter or setter");
        });
        // Twice, as Hibernate does: once for its copy of the loaded list and once to save it.
        String copy = copying.encode(back);
        assertThat(copy).isEqualTo(json);
        assertThat(copying.encode(copying.decode(copy, type))).isEqualTo(json);
        assertThat(output).containsOnlyOnce("WARN").contains(type.getName() + ".offers");
    }

    /** A long text whose field has become an enum: the reason is shown in the admin and logged, so it stays one line. */
    @Test
    void theReasonQuotesOnlyTheStartOfALongValue(CapturedOutput output) {
        String stored = "First line\\r\\nsecond\\u2028third " + "x".repeat(5000);

        RecordList<TestSection> back = sections.decode(array(TEXT.replace("LOUD", stored)), TestSection.class);

        String reason = "tone: 'First line second third " + "x".repeat(16) + "…' is not one of CALM, LOUD";
        assertThat(back.unread().getFirst().reason()).isEqualTo(reason);
        assertThat(output.getOut()).contains(reason.substring("tone: ".length())).doesNotContain("x".repeat(17));
    }

    /** Each keeps the place it had, counted from the start of the list, as far as the list is still that long. */
    @Test
    void unreadRecordsKeepTheirPlaceWhenTheListChanges() {
        String other = GONE.replace("g1", "g2");
        String json = array(TEXT, GONE, other, GALLERY);

        RecordList<TestSection> back = sections.decode(json, TestSection.class);
        back.remove(1);
        assertThat(sections.encode(back)).isEqualTo(array(TEXT, GONE, other));
        back.clear();
        assertThat(sections.encode(back)).isEqualTo(array(GONE, other));

        back = sections.decode(json, TestSection.class);
        back.removeFirst();
        assertThat(sections.encode(back)).isEqualTo(array(GALLERY, GONE, other));

        back = sections.decode(json, TestSection.class);
        back.add(new TestTextSection());
        assertThat(sections.encode(back)).startsWith("[" + String.join(",", TEXT, GONE, other, GALLERY) + ",{");
    }

    @Test
    void aFreshListDropsThem() {
        RecordList<TestSection> back = sections.decode(array(TEXT, GONE), TestSection.class);

        assertThat(sections.encode(new ArrayList<>(back))).isEqualTo(array(TEXT));
    }

    /** What the CMS noted about a record it can read stays with it, though no code sees it. */
    @Test
    void storedRefsAreCarriedThrough() {
        String refs = ",\"_refs\":{\"media\":[12],\"items\":[[\"author\",3]]}}";
        String json = array(TEXT.replace("}", refs));

        assertThat(sections.encode(sections.decode(json, TestSection.class))).isEqualTo(json);
    }

    // Stored records exactly as the codec writes them.
    private static final String TEXT = "{\"_type\":\"text\",\"_id\":\"t1\",\"heading\":\"Hello\","
            + "\"body\":\"<p>x</p>\",\"tone\":\"LOUD\"}";
    private static final String GALLERY = "{\"_type\":\"gallery\",\"_id\":\"p1\",\"images\":[2,1],\"photographer\":7,"
            + "\"links\":[{\"_type\":\"test-author-link\",\"_id\":\"l1\",\"label\":\"Site\",\"url\":\"https://e.org\"}],\"captions\":[]}";
    private static final String GONE = "{\"_id\":\"g1\",\"_type\":\"gone\",\"title\":\"Kept\",\"price\":1.50,"
            + "\"big\":12345678901234567890,\"nothing\":null,\"list\":[1,{\"a\":true}],\"_refs\":{\"media\":[12]}}";

    private static String array(String... records) {
        return "[" + String.join(",", records) + "]";
    }

    /** To Java an Offer, but on this site a record class of another list. */
    public static class SpecialOffer extends Offer {
    }

    /** Such a record would be stored under its own name, and that list could not read it back. */
    @Test
    void aRecordTheListMayNotHoldIsRefusedWhenWritten() {
        CmsRecordRegistry both = Records.of(CopyingSetter.class, Offer.class, SpecialOffer.class);
        RecordCodec offers = new RecordCodec(() -> both);
        CopyingSetter holder = new CopyingSetter();
        holder.setOffers(List.of(new SpecialOffer()));

        assertThat(offers.encode(List.of(new SpecialOffer()), SpecialOffer.class)).contains("special-offer");
        assertThatThrownBy(() -> offers.encode(List.of(new Offer(), new SpecialOffer()), Offer.class))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(SpecialOffer.class.getName() + " can't be stored in this list of records, which holds: offer");
        assertThatThrownBy(() -> offers.encode(List.of(holder), CopyingSetter.class))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("which holds: offer");
    }

    private static HeroSection hero(String heading) {
        HeroSection hero = new HeroSection();
        hero.setHeading(heading);
        return hero;
    }

    private static Tree tree(String label, Tree... children) {
        Tree tree = new Tree();
        tree.setLabel(label);
        tree.setChildren(Arrays.asList(children));
        return tree;
    }
}
