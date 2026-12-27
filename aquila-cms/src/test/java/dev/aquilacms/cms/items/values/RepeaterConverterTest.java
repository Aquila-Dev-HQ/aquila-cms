package dev.aquilacms.cms.items.values;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.testhost.content.TestAuthor;
import com.example.testhost.content.TestAuthorLink;
import com.example.testhost.content.TestGallerySection;
import com.example.testhost.content.TestPlain;
import com.example.testhost.content.TestPost;
import com.example.testhost.content.TestSection;
import com.example.testhost.content.TestTextSection;
import com.example.typefixtures.Fixtures;
import dev.aquilacms.cms.content.CmsField;
import dev.aquilacms.cms.content.LinkRef;
import dev.aquilacms.cms.content.MediaRef;
import dev.aquilacms.cms.content.PublicationStatus;
import dev.aquilacms.cms.content.RecordModel;
import dev.aquilacms.cms.controller.dto.LinkView;
import dev.aquilacms.cms.controller.dto.MediaView;
import dev.aquilacms.cms.items.BindMode;
import dev.aquilacms.cms.model.MediaAsset;
import dev.aquilacms.cms.records.CmsRecordRegistry;
import dev.aquilacms.cms.records.RawRecord;
import dev.aquilacms.cms.records.RecordCodec;
import dev.aquilacms.cms.records.RecordList;
import dev.aquilacms.cms.records.RecordScanner;
import dev.aquilacms.cms.service.RichTextSanitizer;
import dev.aquilacms.cms.types.CmsFieldDescriptor;
import dev.aquilacms.cms.types.CmsLabels;
import dev.aquilacms.cms.types.CmsOptionSources;
import dev.aquilacms.cms.types.CmsTypeRegistry;
import dev.aquilacms.core.EntityRegistry;
import dev.aquilacms.core.Model;
import jakarta.persistence.EntityManager;
import jakarta.validation.Validation;
import jakarta.validation.constraints.NotEmpty;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Unit tests, like {@link ConvertersTest}: the real converters, scanner and Bean Validation, with a Mockito stand-in
 * for the database. The lists used are {@code TestPost.sections} (mixed), {@code TestAuthor.links} (plain), and those
 * inside the record classes below.
 */
class RepeaterConverterTest {

    /** What the test host's record classes lack: options from a bean, a default, a link to a type that isn't public. */
    public static class Card extends RecordModel {
        @CmsField(options = Fixtures.Choices.class) private String choice;
        @CmsField private int columns = 3;
        @CmsField private MediaRef cover;
        @CmsField private LinkRef<TestPost> post;
        @CmsField private LinkRef<TestPlain> desk;
        @CmsField @NotEmpty private List<Card> cards = new ArrayList<>();

        public String getChoice() { return choice; }
        public void setChoice(String v) { choice = v; }
        public int getColumns() { return columns; }
        public void setColumns(int v) { columns = v; }
        public MediaRef getCover() { return cover; }
        public void setCover(MediaRef v) { cover = v; }
        public LinkRef<TestPost> getPost() { return post; }
        public void setPost(LinkRef<TestPost> v) { post = v; }
        public LinkRef<TestPlain> getDesk() { return desk; }
        public void setDesk(LinkRef<TestPlain> v) { desk = v; }
        public List<Card> getCards() { return cards; }
        public void setCards(List<Card> v) { cards = v; }
    }

    /** A record class of its own list, and by inheritance a {@code TestAuthorLink}. */
    public static class SpecialLink extends TestAuthorLink {
    }

    public static class CopyingSetter extends RecordModel {
        @CmsField private List<TestAuthorLink> links = new ArrayList<>();
        public List<TestAuthorLink> getLinks() { return links; }
        public void setLinks(List<TestAuthorLink> v) { links = new ArrayList<>(v); }
    }

    public static class CopyingGetter extends RecordModel {
        @CmsField private List<TestAuthorLink> links = new ArrayList<>();
        public List<TestAuthorLink> getLinks() { return List.copyOf(links); }
        public void setLinks(List<TestAuthorLink> v) { links = v; }
    }

    private final EntityManager em = mock(EntityManager.class);
    private final CmsRecordRegistry records = new CmsRecordRegistry(RecordScanner.scan(
            Map.of("Post.sections", TestSection.class, "Author.links", TestAuthorLink.class, "Owner.cards", Card.class,
                    "Owner.special", SpecialLink.class, "Owner.a", CopyingSetter.class, "Owner.b", CopyingGetter.class),
            List.of(), Map.<Class<?>, List<Class<?>>>of(
                    TestSection.class, List.of(TestTextSection.class, TestGallerySection.class))::get,
            c -> c.asSubclass(Model.class), c -> List.of("choices")));
    private final CmsTypeRegistry types = types();
    private final RichTextSanitizer sanitizer = new RichTextSanitizer();
    private final Set<Long> richMedia = new LinkedHashSet<>();
    private final RepeaterConverter repeater = repeater();
    private final RecordCodec codec = new RecordCodec(() -> records);
    private final ReadContext admin = new ReadContext(ReadMode.ADMIN, "https://cdn.test", types,
            new CmsLabels(new StaticMessageSource()));
    private final ReadContext pub = new ReadContext(ReadMode.PUBLIC, "https://cdn.test", types,
            new CmsLabels(new StaticMessageSource()));

    private CmsTypeRegistry types() {
        EntityRegistry er = mock(EntityRegistry.class);
        when(er.entityClasses()).thenReturn(Set.of(TestPost.class, TestAuthor.class, TestPlain.class));
        when(er.activeClass(any())).thenAnswer(i -> i.getArgument(0));
        return new CmsTypeRegistry(er, mock(ConfigurableListableBeanFactory.class), records);
    }

    private RepeaterConverter repeater() {
        CmsOptionSources options = mock(CmsOptionSources.class);
        when(options.of(any())).thenReturn(Map.of("a", "A"));
        FieldConverters[] all = new FieldConverters[1]; // the repeater needs the others, and they include it
        RepeaterConverter c = new RepeaterConverter(() -> all[0], records,
                Validation.buildDefaultValidatorFactory().getValidator(), em);
        all[0] = new FieldConverters(List.of(new TextConverter(), new RichTextConverter(sanitizer),
                new NumberConverter(), new SelectConverter(options), new MediaConverter(), new MediaListConverter(),
                new LinkConverter(), c));
        return c;
    }

    // ---- fixtures ---------------------------------------------------------------------------------------------

    private CmsFieldDescriptor sections() {
        return types.get("test-post").field("sections").orElseThrow();
    }

    private CmsFieldDescriptor links() {
        return types.get("test-author").field("links").orElseThrow();
    }

    private CmsFieldDescriptor cards() {
        return records.get("card").field("cards");
    }

    private WriteContext ctx(BindMode mode, List<RawRecord> unread) {
        return new WriteContext(em, types, sanitizer, richMedia, mode, unread, new HashSet<>());
    }

    private RecordList<?> write(CmsFieldDescriptor f, Object... sent) {
        return write(f, ctx(BindMode.STRICT, List.of()), sent);
    }

    private RecordList<?> write(CmsFieldDescriptor f, WriteContext ctx, Object... sent) {
        return (RecordList<?>) repeater.write(Arrays.asList(sent), f, ctx);
    }

    private Map<String, String> errors(CmsFieldDescriptor f, Object... sent) {
        return errors(f, ctx(BindMode.STRICT, List.of()), sent);
    }

    private Map<String, String> errors(CmsFieldDescriptor f, WriteContext ctx, Object... sent) {
        return catchThrowableOfType(RecordErrors.class, () -> write(f, ctx, sent)).errors();
    }

    /** Keys and values in turn; unlike Map.of it takes null values and keeps the order. */
    private static Map<String, Object> map(Object... keysAndValues) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            out.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return out;
    }

    private static Map<String, Object> link(String id, String label) {
        return map("_type", "test-author-link", "_id", id, "label", label, "url", "https://e.org");
    }

    private static MediaAsset asset(long id) {
        MediaAsset a = new MediaAsset();
        ReflectionTestUtils.setField(a, "id", id);
        a.setFilename("a.png");
        a.setMimeType("image/png");
        return a;
    }

    private static <T extends Model> T withId(T entity, long id) {
        ReflectionTestUtils.setField(entity, "id", id);
        return entity;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> first(Object list) {
        return ((List<Map<String, Object>>) list).getFirst();
    }

    // ---- ids and types ----------------------------------------------------------------------------------------

    @Test
    void aRecordGetsAnIdOnceAndKeepsIt() {
        RecordList<?> out = write(links(), link(null, "A"), link(" ", "B"), link("kept", "C"));

        assertThat(out).extracting(r -> ((RecordModel) r).getRecordId())
                .satisfiesExactly(id -> assertThat(id).asString().matches("[a-z0-9]{12}"),
                        id -> assertThat(id).asString().matches("[a-z0-9]{12}"),
                        id -> assertThat(id).isEqualTo("kept"));
        assertThat(errors(links(), map("_id", 5, "label", "A", "url", "u"))).containsExactly(entry("[0]._id", "must be text"));
    }

    @Test
    void aDuplicateIdIsAnErrorAtTheSecondRecord() {
        String message = "has the same _id as another record of this item";

        assertThat(errors(links(), link("a", "A"), link("a", "B"))).containsExactly(entry("[1]", message));
        // Within the item: at another depth, and in another field (the context is that of the whole item).
        assertThat(errors(sections(), map("_type", "gallery", "_id", "a", "links", List.of(link("a", "A")))))
                .containsExactly(entry("[0].links[0]", message));
        WriteContext item = ctx(BindMode.STRICT, List.of());
        write(links(), item, link("a", "A"));
        assertThat(errors(links(), item, link("a", "A"))).containsExactly(entry("[0]", message));
    }

    @Test
    void onlyAPlainListMayLeaveOutTheType() {
        assertThat(write(links(), map("label", "A", "url", "u"))).singleElement().isInstanceOf(TestAuthorLink.class);
        assertThat(errors(sections(), map("heading", "A"))).containsExactly(entry("[0]", "_type is missing"));
    }

    /** SpecialLink is a TestAuthorLink to Java, but stored in this list it could not be read back. */
    @Test
    void aRecordOfAnotherListsClassIsRefused() {
        String message = "a record of type 'special-link' is not allowed in this list";
        Map<String, Object> special = map("_type", "special-link", "_id", "s", "label", "A", "url", "u");

        assertThat(errors(links(), special)).containsExactly(entry("[0]", message));
        assertThat(errors(sections(), map("_type", "gallery", "links", List.of(link("a", "A"), special))))
                .containsExactly(entry("[0].links[1]", message));
    }

    @Test
    void whatIsNotAListOfRecordsIsRefused() {
        assertThat(catchThrowableOfType(RecordErrors.class,
                () -> repeater.write("x", links(), ctx(BindMode.STRICT, List.of()))).errors())
                .containsExactly(entry("", "must be a list of records"));
        assertThat(errors(links(), "x", null))
                .containsExactly(entry("[0]", "must be a record"), entry("[1]", "must be a record"));
        assertThat(repeater.write(null, links(), ctx(BindMode.STRICT, List.of()))).isEqualTo(List.of());
    }

    // ---- inner fields -----------------------------------------------------------------------------------------

    @Test
    void innerValuesGoThroughTheirOwnConverters() {
        when(em.find(MediaAsset.class, 7L)).thenReturn(asset(7));
        when(em.find(TestAuthor.class, 3L)).thenReturn(withId(new TestAuthor(), 3));

        RecordList<?> out = write(sections(), map("_type", "gallery", "images", List.of(7), "photographer", 3,
                "captions", List.of(map("body", "<p>x<script>bad()</script></p><img data-cms-media=\"7\">"))));

        TestGallerySection gallery = (TestGallerySection) out.getFirst();
        assertThat(gallery.getImages()).containsExactly(new MediaRef(7));
        assertThat(gallery.getPhotographer()).isEqualTo(new LinkRef<>(3));
        assertThat(gallery.getCaptions().getFirst().getBody()).contains("<p>x</p>").doesNotContain("script");
        assertThat(richMedia).containsExactly(7L);
        assertThat(errors(sections(), map("_type", "gallery", "images", List.of(8), "photographer", 4)))
                .containsExactly(entry("[0].images", "media #8 not found"),
                        entry("[0].photographer", "test-author #4 not found"));
    }

    @Test
    void beanValidationRunsOnEachRecord() {
        assertThat(errors(links(), link("a", " "))).containsExactly(entry("[0].label", "must not be blank"));
    }

    @Test
    void aNestedErrorNamesTheWholePath() {
        Map<String, Object> noUrl = map("_id", "b", "label", "B", "url", "");

        assertThat(errors(sections(), map("_type", "gallery", "links", List.of(link("a", "A"), noUrl)),
                map("_type", "text", "heading", 5)))
                .containsExactly(entry("[0].links[1].url", "must not be blank"), entry("[1].heading", "must be text"));
    }

    /** The outer card's list could not be set, so @NotEmpty would complain about a list that was in fact sent. */
    @Test
    void aFieldWithErrorsInsideIsNotAlsoCalledEmpty() {
        Map<String, String> errors = errors(cards(), map("cards", List.of(map("cards", List.of(), "columns", "x"))));

        assertThat(errors).containsOnly(entry("[0].cards[0].columns", "must be a number"),
                entry("[0].cards[0].cards", "must not be empty"));
    }

    @Test
    void unknownKeysAreDropped() {
        RecordList<?> out = write(links(), map("label", "A", "url", "u", "gone", 1, "_refs", map("media", List.of(1)),
                "_unknown", true));

        assertThat(codec.encode(out)).doesNotContain("gone").doesNotContain("_refs").doesNotContain("_unknown");
    }

    @Test
    void aMissingKeyKeepsTheClassDefaultAndNullClearsAPrimitive() {
        WriteContext lenient = ctx(BindMode.LENIENT, List.of()); // so that @NotEmpty is out of the way

        assertThat(((Card) write(cards(), lenient, map()).getFirst()).getColumns()).isEqualTo(3);
        assertThat(((Card) write(cards(), lenient, map("columns", null)).getFirst()).getColumns()).isZero();
    }

    @Test
    void tooLongIsAnErrorOnTheList() {
        Object[] many = new Object[200];
        Arrays.setAll(many, i -> link("id" + i, "x".repeat(80)));
        // The same records in a list inside a record, which has no column of its own and so no limit.
        int length = codec.encode(write(listOf("test-author-link"), many)).length();

        assertThat(errors(links(), many))
                .containsExactly(entry("", "is too long: " + length + " of at most 20000 characters"));
        assertThat(write(links(), Arrays.copyOf(many, 100))).hasSize(100);
    }

    // ---- modes ------------------------------------------------------------------------------------------------

    @Test
    void lenientSkipsABadValueAndKeepsTheRecord() {
        RecordList<?> out = write(sections(), ctx(BindMode.LENIENT, List.of()),
                map("_type", "text", "_id", "t", "heading", "Kept", "tone", "NOPE"),
                map("_type", "gone", "_id", "g"),
                map("_type", "gallery", "links", List.of(map("label", "A", "url", 5))));

        assertThat(out).hasSize(2);
        assertThat(out.unread()).isEmpty();
        TestTextSection text = (TestTextSection) out.getFirst();
        assertThat(text.getHeading()).isEqualTo("Kept");
        assertThat(text.getTone()).isNull();
        TestAuthorLink link = ((TestGallerySection) out.get(1)).getLinks().getFirst();
        assertThat(link.getLabel()).isEqualTo("A");
        assertThat(link.getUrl()).isNull();
    }

    @Test
    void aStaleOptionIsOnlyKeptWhereItIsAllowed() {
        Map<String, Object> inner = map("_id", "b", "choice", "old", "cards", List.of());
        Map<String, Object> card = map("_id", "a", "choice", "old", "cards", List.of(inner));

        assertThat(errors(cards(), card)).containsEntry("[0].choice", "must be one of: a")
                .containsEntry("[0].cards[0].choice", "must be one of: a");
        // The rest is still checked: the inner card's own list is empty.
        assertThat(errors(cards(), ctx(BindMode.STRICT_EXCEPT_OPTIONS, List.of()), card))
                .containsExactly(entry("[0].cards[0].cards", "must not be empty"));
    }

    // ---- records without a class, or that can't be read ---------------------------------------------------------

    private static final String REFS = ",\"_refs\":{\"media\":[12]}}";
    private static final String GONE = "{\"_type\":\"gone\",\"_id\":\"g1\",\"title\":\"Kept\",\"price\":1.50,"
            + "\"big\":12345678901234567890,\"nothing\":null,"
            + "\"list\":[{\"_type\":\"text\",\"_id\":\"n1\",\"_refs\":{\"media\":[3]}}]" + REFS;
    private static final String UNREADABLE = "{\"_type\":\"text\",\"_id\":\"t2\",\"heading\":\"Old\",\"body\":null,"
            + "\"tone\":\"SHOUTING\"" + REFS;

    /** What the browser returns: JSON.parse has made every number a double. */
    private static Map<String, Object> goneFromTheAdmin() {
        return map("_type", "gone", "_id", "g1", "title", "Kept", "price", 1.5, "big", 12345678901234567000d,
                "nothing", null, "list", List.of(map("_type", "text", "_id", "n1")), "_unknown", true);
    }

    private RecordList<TestSection> stored(String... json) {
        return codec.decode("[" + String.join(",", json) + "]", TestSection.class);
    }

    private WriteContext on(RecordList<?> live) {
        return ctx(BindMode.STRICT, codec.unreadIn(live));
    }

    @Test
    void unknownNewRecordIsRefused() {
        assertThat(errors(sections(), goneFromTheAdmin())).containsExactly(entry("[0]", "unknown record type 'gone'"));
        // The same _id is not enough, nor the same content under another _id.
        Map<String, Object> changed = goneFromTheAdmin();
        changed.put("title", "<script>");
        Map<String, Object> copied = goneFromTheAdmin();
        copied.put("_id", "g2");
        Map<String, Object> more = goneFromTheAdmin();
        more.put("extra", null);
        assertThat(errors(sections(), on(stored(GONE)), changed, copied, more)).containsOnlyKeys("[0]", "[1]", "[2]");
    }

    @Test
    void unknownStoredRecordPasses() {
        String text = "{\"_type\":\"text\",\"_id\":\"t1\",\"heading\":\"Hi\",\"body\":null,\"tone\":null}";
        RecordList<TestSection> live = stored(GONE, text, UNREADABLE);

        List<?> sent = (List<?>) repeater.read(live, sections(), admin);
        RecordList<?> fromRead = write(sections(), on(live), sent.toArray());
        RecordList<?> fromBrowser = write(sections(), on(live), goneFromTheAdmin());

        assertThat(codec.encode(fromRead)).isEqualTo("[" + String.join(",", GONE, text, UNREADABLE) + "]");
        assertThat(codec.encode(fromBrowser)).isEqualTo("[" + GONE + "]"); // with every digit, and its _refs
    }

    @Test
    void aStoredRecordCannotBeSentTwiceOrWithOtherRefs() {
        Map<String, Object> forged = goneFromTheAdmin();
        forged.put("_refs", map("media", List.of(99)));

        assertThat(codec.encode(write(sections(), on(stored(GONE)), forged))).isEqualTo("[" + GONE + "]");
        assertThat(errors(sections(), on(stored(GONE)), goneFromTheAdmin(), goneFromTheAdmin())).containsOnlyKeys("[1]");
    }

    @Test
    void anUnreadRecordInsideARecordPassesToo() {
        String json = "{\"_type\":\"gallery\",\"_id\":\"p1\",\"images\":[],\"photographer\":null,\"links\":["
                + GONE + "],\"captions\":[]}";
        RecordList<TestSection> live = stored(json);

        List<?> sent = (List<?>) repeater.read(live, sections(), admin);

        // The record around it now notes what is inside.
        assertThat(codec.encode(write(sections(), on(live), sent.toArray())))
                .isEqualTo("[" + json.substring(0, json.length() - 1) + REFS + "]");
        assertThat(errors(sections(), sent.toArray()))
                .containsExactly(entry("[0].links[0]", "unknown record type 'gone'"));
    }

    /** Edited until it fits, an unreadable record is an ordinary one again. */
    @Test
    void anUnreadableRecordThatWasRepairedIsRead() {
        RecordList<?> out = write(sections(), on(stored(UNREADABLE)),
                map("_type", "text", "_id", "t2", "heading", "Old", "body", null, "tone", "CALM"));

        assertThat(out).hasSize(1);
        assertThat(out.unread()).isEmpty();
    }

    /** Otherwise the next save would erase the unread record, though nobody removed it. */
    @ParameterizedTest
    @ValueSource(classes = {CopyingSetter.class, CopyingGetter.class})
    void aRecordClassThatCopiesItsListCannotLoseAnUnreadRecord(Class<? extends RecordModel> type) {
        CmsFieldDescriptor field = listOf(records.forClass(type).name());
        Map<String, Object> holder = map("_id", "h", "links", List.of(link("a", "A")));

        assertThat(write(field, holder)).hasSize(1); // copying alone does no harm

        holder.put("links", List.of(link("a", "A"), goneFromTheAdmin()));
        assertThat(errors(field, on(stored(GONE)), holder)).hasSize(1).hasEntrySatisfying("[0].links",
                m -> assertThat(m).contains("can't be read").contains(type.getSimpleName() + " copies the list"));
    }

    /** A plain list of one record class; everything else as in Card.cards. */
    private CmsFieldDescriptor listOf(String recordName) {
        CmsFieldDescriptor f = cards();
        return new CmsFieldDescriptor(f.name(), f.type(), f.owner(), f.javaType(), f.required(), f.maxLength(),
                f.min(), f.max(), f.integer(), f.title(), f.listed(), f.searchable(), f.filterable(), f.order(),
                f.labelFallback(), f.helpFallback(), f.enumType(), f.optionsSource(), f.linkTarget(), f.field(),
                List.of(recordName), false);
    }

    // ---- references ---------------------------------------------------------------------------------------------

    private static String image(long id) {
        return "<p><img data-cms-media=\"" + id + "\"></p>";
    }

    @Test
    void referencesAreFoundAtAnyDepth() {
        RecordList<TestSection> live = stored(GONE, "{\"_type\":\"gallery\",\"_id\":\"p1\",\"images\":[2,1,null],"
                + "\"photographer\":7,\"links\":[" + UNREADABLE.replace("12", "13") + "]}");

        // The image inside GONE's own list counts through the _refs of GONE, which cover everything in it.
        assertThat(repeater.references(live, sections(), types)).containsExactlyInAnyOrder(
                new TargetRef(TargetRef.MEDIA, 12), new TargetRef(TargetRef.MEDIA, 13),
                new TargetRef(TargetRef.MEDIA, 2), new TargetRef(TargetRef.MEDIA, 1), new TargetRef("test-author", 7));
        assertThat(repeater.references(null, sections(), types)).isEmpty();
    }

    @Test
    void eachRecordNotesWhatItRefersTo() {
        for (long id : new long[] {1, 2, 3, 4}) {
            when(em.find(MediaAsset.class, id)).thenReturn(asset(id));
        }
        when(em.find(TestAuthor.class, 7L)).thenReturn(withId(new TestAuthor(), 7));

        RecordList<?> out = write(sections(),
                map("_type", "text", "_id", "a", "body", image(1)),
                map("_type", "gallery", "_id", "b", "images", List.of(2, 3), "photographer", 7, "captions",
                        List.of(map("_type", "text", "_id", "c", "body", image(4) + image(2)))),
                map("_type", "text", "_id", "d", "body", "<p>None</p>", "_refs", map("media", List.of(9))));

        String json = codec.encode(out);
        assertThat(json).contains("\"_refs\":{\"media\":[1]}}")
                .contains("\"_refs\":{\"media\":[4,2]}}]") // the caption's
                .contains("\"_refs\":{\"media\":[2,3,4],\"items\":[[\"test-author\",7]]}}") // the gallery's
                .endsWith("\"body\":\"<p>None</p>\",\"tone\":null}]");
        assertThat(richMedia).containsExactlyInAnyOrder(1L, 4L, 2L);
        // Kept as RICH_TEXT, so not reported a second time.
        assertThat(repeater.references(out, sections(), types)).containsExactlyInAnyOrder(
                new TargetRef(TargetRef.MEDIA, 2), new TargetRef(TargetRef.MEDIA, 3), new TargetRef("test-author", 7));
    }

    @Test
    void refsThatMakeNoSenseAreIgnored() {
        String odd = "{\"_type\":\"gone\",\"_id\":\"g%s\",\"_refs\":%s}";

        assertThat(repeater.references(stored(odd.formatted(1, "[1]"), odd.formatted(2, "{\"media\":3,\"items\":[4,[5]]}"),
                odd.formatted(3, "{\"media\":[\"x\",null,6],\"items\":[[\"author\",\"y\"],[null,1]]}")), sections(), types))
                .containsExactly(new TargetRef(TargetRef.MEDIA, 6));
    }

    /** What a pending edit stores: the request shape, with every record's _refs. */
    @Test
    void theDraftShapeHasTheRefs() {
        when(em.find(MediaAsset.class, 2L)).thenReturn(asset(2));
        RecordList<?> out = write(sections(), on(stored(GONE)), goneFromTheAdmin(), map("_type", "gallery", "_id", "b",
                "captions", List.of(map("_type", "text", "_id", "c", "body", image(2)))));

        List<?> draft = (List<?>) repeater.toDraft(out, sections());

        assertThat(draft.getFirst()).isEqualTo(codec.unreadIn(stored(GONE)).getFirst().raw());
        Map<?, ?> gallery = (Map<?, ?>) draft.get(1);
        assertThat(gallery.get("_refs")).isEqualTo(Map.of("media", List.of(2L)));
        assertThat(first(gallery.get("captions")).get("_refs")).isEqualTo(Map.of("media", List.of(2L)));
        assertThat(repeater.toRequest(out, sections()).toString()).doesNotContain("_refs");
    }

    // ---- reading ----------------------------------------------------------------------------------------------

    @Test
    void theAdminSeesUnreadRecordsWithoutTheirRefs() {
        List<?> read = (List<?>) repeater.read(stored(GONE, UNREADABLE), sections(), admin);

        Map<String, Object> gone = first(read);
        assertThat(gone).containsOnlyKeys("_type", "_id", "title", "price", "big", "nothing", "list", "_unknown")
                .containsEntry("title", "Kept").containsEntry("_unknown", true)
                .containsEntry("list", List.of(map("_type", "text", "_id", "n1")));
        assertThat(read.get(1)).isEqualTo(map("_type", "text", "_id", "t2", "heading", "Old", "body", null,
                "tone", "SHOUTING", "_unknown", true, "_reason", "tone: 'SHOUTING' is not one of CALM, LOUD"));
    }

    @Test
    void theAdminSeesMediaAndLinksAsObjects() {
        when(em.find(MediaAsset.class, 7L)).thenReturn(asset(7));
        TestAuthor ann = withId(new TestAuthor(), 3);
        ann.setName("Ann");
        when(em.find(TestAuthor.class, 3L)).thenReturn(ann);
        TestGallerySection gallery = new TestGallerySection();
        gallery.setImages(List.of(new MediaRef(7), new MediaRef(8))); // 8 no longer exists
        gallery.setPhotographer(new LinkRef<>(3));

        Map<String, Object> read = first(repeater.read(List.of(gallery), sections(), admin));

        assertThat(read).containsOnlyKeys("_type", "_id", "images", "photographer", "links", "captions")
                .containsEntry("_type", "gallery").containsEntry("_id", gallery.getRecordId())
                .containsEntry("photographer", new LinkView(3, "Ann", null)).containsEntry("links", List.of());
        assertThat((List<?>) read.get("images")).extracting(m -> ((MediaView) m).id()).containsExactly(7L);
    }

    @Test
    void thePublicSeesOnlyWhatItMay() {
        TestPost draft = withId(new TestPost(), 9);
        draft.setTitle("Draft");
        when(em.find(TestPost.class, 9L)).thenReturn(draft);
        Card card = new Card();
        card.setPost(new LinkRef<>(9));
        card.setDesk(new LinkRef<>(5));
        TestTextSection text = new TestTextSection();
        text.setBody("<p><img src=\"/cms/media/7/a.png\" data-cms-media=\"7\"></p>");
        RecordList<TestSection> mixed = stored(GONE, UNREADABLE);
        mixed.add(text);

        // The link to a draft is null; "desk", whose type the public API doesn't serve, is not there at all.
        assertThat(first(repeater.read(List.of(card), cards(), pub)))
                .containsOnlyKeys("_type", "_id", "choice", "columns", "cover", "post", "cards")
                .containsEntry("post", null);
        draft.getPublication().setStatus(PublicationStatus.PUBLISHED);
        assertThat(first(repeater.read(List.of(card), cards(), pub))).containsEntry("post", new LinkView(9, "Draft", null));
        List<?> read = (List<?>) repeater.read(mixed, sections(), pub);
        assertThat(read).hasSize(1);
        assertThat((String) first(read).get("body")).contains("https://cdn.test/cms/media/7/a.png");
    }

    @Test
    void theRequestShapeIsTheStoredOneWithoutRefs() {
        String text = "{\"_type\":\"text\",\"_id\":\"t1\",\"heading\":\"Hi\",\"body\":null,\"tone\":\"CALM\"";
        String gallery = "{\"_type\":\"gallery\",\"_id\":\"p1\",\"images\":[2,1],\"photographer\":7,\"links\":["
                + UNREADABLE + "],\"captions\":[]}";

        Object request = repeater.toRequest(stored(text + REFS, GONE, gallery), sections());

        assertThat(request).isEqualTo(List.of(
                map("_type", "text", "_id", "t1", "heading", "Hi", "body", null, "tone", "CALM"),
                codec.unreadIn(stored(GONE)).getFirst().withoutRefs(),
                map("_type", "gallery", "_id", "p1", "images", List.of(2L, 1L), "photographer", 7L, "links",
                        List.of(map("_type", "text", "_id", "t2", "heading", "Old", "body", null, "tone", "SHOUTING")),
                        "captions", List.of())));
        assertThat(request.toString()).doesNotContain("_refs").doesNotContain("_unknown");
        assertThat(repeater.toRequest(null, sections())).isEqualTo(List.of());
    }

    /** A replayed draft goes through write with what toRequest gave, and must come out the same. */
    @ParameterizedTest
    @EnumSource(BindMode.class)
    void whatToRequestGivesIsAccepted(BindMode mode) {
        when(em.find(MediaAsset.class, 7L)).thenReturn(asset(7));
        RecordList<TestSection> live = stored(GONE, "{\"_type\":\"gallery\",\"_id\":\"p1\",\"images\":[7]}", UNREADABLE);
        Object request = repeater.toRequest(live, sections());

        Object back = repeater.write(request, sections(), ctx(mode, codec.unreadIn(live)));

        assertThat(repeater.toRequest(back, sections())).isEqualTo(request);
        assertThat(((RecordList<?>) back).unread()).hasSize(2);
    }
}
