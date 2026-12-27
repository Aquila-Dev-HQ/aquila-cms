package dev.aquilacms.cms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.testhost.TestHostApplication;
import dev.aquilacms.cms.support.AdminSession;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The public read API end to end. Items are made through the admin API (what a site editor does), then read without
 * logging in. The tables are shared with other ITs, so every test scopes its lists with a unique tag it put on its
 * own posts. {@code open-in-view=false} for the whole test host (see application.yml) makes each of these also prove
 * that responses are built inside a transaction.
 */
@SpringBootTest(classes = TestHostApplication.class)
@AutoConfigureMockMvc
class PublicApiIT {

    static final String ADMIN = "/cms/api/admin/types/";
    static final String CONTENT = "/cms/api/content/";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    final JsonMapper json = JsonMapper.builder().build();
    RequestPostProcessor admin;

    @BeforeEach
    void login() throws Exception {
        admin = AdminSession.login(mvc);
    }

    private static String token() {
        // Letters only, and still unique: each hex digit becomes its own letter (0-9 -> g-p). Turning every digit into
        // the same "x" made two tokens equal now and then, and these ITs share one database.
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12).chars()
                .map(c -> Character.isDigit(c) ? 'g' + (c - '0') : c)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
    }

    private ResultActions send(MockHttpServletRequestBuilder b) throws Exception {
        return mvc.perform(b.with(admin));
    }

    private ResultActions body(MockHttpServletRequestBuilder b, String body) throws Exception {
        return send(b.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private JsonNode read(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    /** Creates a draft post tagged {@code tag}; {@code extra} is more JSON members ("," first) or empty. */
    private long newPost(String title, String tag, String extra) throws Exception {
        return read(body(post(ADMIN + "test-post/items"),
                "{\"data\":{\"title\":\"" + title + "\",\"tags\":[\"" + tag + "\"]" + extra + "}}")
                .andExpect(status().isCreated())).get("id").asLong();
    }

    private long publish(long id) throws Exception {
        send(post(ADMIN + "test-post/items/" + id + "/publish")).andExpect(status().isOk());
        return id;
    }

    private String slug(long id) throws Exception {
        return read(send(get(ADMIN + "test-post/items/" + id))).get("publication").get("slug").asString();
    }

    private long author(String name) throws Exception {
        return read(body(post(ADMIN + "test-author/items"), "{\"data\":{\"name\":\"" + name + "\"}}")
                .andExpect(status().isCreated())).get("id").asLong();
    }

    private ResultActions pub(String url) throws Exception {
        return mvc.perform(get(url)); // no admin session: this is the anonymous public API
    }

    @Test
    void listsPublishedPostsNewestFirst() throws Exception {
        String t = token();
        long a = publish(newPost("Alpha " + t, t, ""));
        long b = publish(newPost("Bravo " + t, t, ""));
        newPost("Draft " + t, t, "");
        // an edit of a published post waits as a pending revision: the public still sees the live title
        body(put(ADMIN + "test-post/items/" + a), "{\"data\":{\"title\":\"Edited " + t + "\",\"tags\":[\"" + t + "\"]}}")
                .andExpect(status().isOk());

        pub(CONTENT + "test-post?tags=" + t)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value(b))
                .andExpect(jsonPath("$.items[1].id").value(a))
                .andExpect(jsonPath("$.items[1].data.title").value("Alpha " + t))
                .andExpect(jsonPath("$.items[0].slug").value("bravo-" + t))
                .andExpect(jsonPath("$.items[0].publishedAt").exists())
                .andExpect(jsonPath("$.items[0].updatedAt").exists());
    }

    @Test
    void getBySlug() throws Exception {
        String t = token();
        long id = publish(newPost("Hello " + t, t, ",\"views\":7"));
        pub(CONTENT + "test-post/hello-" + t)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.slug").value("hello-" + t))
                .andExpect(jsonPath("$.data.title").value("Hello " + t))
                .andExpect(jsonPath("$.data.views").value(7));
        pub(CONTENT + "test-post/nope-" + t).andExpect(status().isNotFound());
    }

    @Test
    void draftAndTrashedAre404() throws Exception {
        String t = token();
        long draft = newPost("Draft " + t, t, "");
        long trashed = publish(newPost("Trashed " + t, t, ""));
        send(delete(ADMIN + "test-post/items/" + trashed)).andExpect(status().isNoContent());

        pub(CONTENT + "test-post/" + slug(draft)).andExpect(status().isNotFound());
        pub(CONTENT + "test-post/" + slug(trashed)).andExpect(status().isNotFound());
        // the id is not a key for a publishable type
        pub(CONTENT + "test-post/" + trashed).andExpect(status().isNotFound());
        pub(CONTENT + "test-post?tags=" + t).andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void authorPublicByIdOptIn() throws Exception {
        String t = token();
        long id = author("Ada" + t);
        pub(CONTENT + "test-author/" + id)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.slug").isEmpty())
                .andExpect(jsonPath("$.publishedAt").isEmpty())
                .andExpect(jsonPath("$.data.name").value("Ada" + t));
        pub(CONTENT + "test-author/abc").andExpect(status().isNotFound());
        pub(CONTENT + "test-author/999999").andExpect(status().isNotFound());
        pub(CONTENT + "test-author?name=" + "Ada" + t).andExpect(jsonPath("$.total").value(1));

        send(delete(ADMIN + "test-author/items/" + id)).andExpect(status().isNoContent());
        pub(CONTENT + "test-author/" + id).andExpect(status().isNotFound());
    }

    @Test
    void plainTypeNotPublic() throws Exception {
        pub(CONTENT + "test-plain").andExpect(status().isNotFound());
        pub(CONTENT + "test-plain/1").andExpect(status().isNotFound());
        pub("/cms/api/types/test-plain").andExpect(status().isNotFound());
        pub(CONTENT + "no-such-type").andExpect(status().isNotFound());
        pub("/cms/api/types/no-such-type").andExpect(status().isNotFound());
    }

    @Test
    void internalNoteNeverExposed() throws Exception {
        String t = token();
        long id = publish(newPost("Secretive " + t, t, ""));
        jdbc.update("update test_post set internal_note = ? where id = ?", "TOPSECRET" + t, id);

        String list = pub(CONTENT + "test-post?tags=" + t).andReturn().getResponse().getContentAsString();
        String one = pub(CONTENT + "test-post/secretive-" + t).andReturn().getResponse().getContentAsString();
        assertThat(list).doesNotContain("TOPSECRET").doesNotContain("internalNote");
        assertThat(one).doesNotContain("TOPSECRET").doesNotContain("internalNote");
        pub("/cms/api/types/test-post").andExpect(jsonPath("$.fields[?(@.key == 'internalNote')]").isEmpty());
    }

    @Test
    void extensionFieldInData() throws Exception {
        String t = token();
        publish(newPost("Seo " + t, t, ",\"metaDescription\":\"About " + t + "\""));
        pub(CONTENT + "test-post/seo-" + t).andExpect(jsonPath("$.data.metaDescription").value("About " + t));
        pub(CONTENT + "test-post?tags=" + t).andExpect(jsonPath("$.items[0].data.metaDescription").value("About " + t));
    }

    @Test
    void linksToHiddenItemsDoNotLeak() throws Exception {
        String t = token();
        long visible = author("Visible " + t);
        long hidden = author("Hidden " + t);
        publish(newPost("Linked " + t, t, ",\"author\":" + hidden + ",\"related\":[" + visible + "," + hidden + "]"));
        publish(newPost("Fine " + t, t, ",\"author\":" + visible));

        // before the trash both links show
        pub(CONTENT + "test-post/linked-" + t)
                .andExpect(jsonPath("$.data.author.id").value(hidden))
                .andExpect(jsonPath("$.data.related.length()").value(2));

        send(delete(ADMIN + "test-author/items/" + hidden)).andExpect(status().isNoContent());

        JsonNode one = read(pub(CONTENT + "test-post/linked-" + t));
        assertThat(one.get("data").get("author").isNull()).isTrue();
        assertThat(one.get("data").get("related")).hasSize(1);
        assertThat(one.get("data").get("related").get(0).get("id").asLong()).isEqualTo(visible);
        assertThat(one.toString()).doesNotContain("Hidden " + t);

        JsonNode list = read(pub(CONTENT + "test-post?tags=" + t + "&sort=title"));
        assertThat(list.get("total").asInt()).isEqualTo(2);
        assertThat(list.get("items").get(0).get("data").get("author").get("id").asLong()).isEqualTo(visible); // "Fine"
        assertThat(list.toString()).doesNotContain("Hidden " + t);
        pub(CONTENT + "test-author/" + hidden).andExpect(status().isNotFound());
    }

    @Test
    void linksToItemsOfPrivateTypesDoNotLeak() throws Exception {
        String t = token();
        long plain = read(body(post(ADMIN + "test-plain/items"), "{\"data\":{\"label\":\"Private " + t + "\"}}")
                .andExpect(status().isCreated())).get("id").asLong();
        long id = read(body(post(ADMIN + "test-author/items"),
                "{\"data\":{\"name\":\"Owner" + t + "\",\"desk\":" + plain + ",\"shelves\":[" + plain + "]}}")
                .andExpect(status().isCreated())).get("id").asLong();

        // The admin shows both links; the public API treats test-plain as if it didn't exist, so the
        // fields that link to it are not part of the public API at all: not in data, the schema, filters or sorts.
        send(get(ADMIN + "test-author/items/" + id))
                .andExpect(jsonPath("$.data.desk.id").value(plain))
                .andExpect(jsonPath("$.data.shelves.length()").value(1));
        JsonNode one = read(pub(CONTENT + "test-author/" + id).andExpect(status().isOk()));
        assertThat(one.get("data").has("name")).isTrue();
        assertThat(one.get("data").has("desk")).isFalse();
        assertThat(one.get("data").has("shelves")).isFalse();
        assertThat(one.toString()).doesNotContain("Private " + t);
        JsonNode list = read(pub(CONTENT + "test-author?name=Owner" + t));
        assertThat(list.get("total").asInt()).isEqualTo(1);
        assertThat(list.get("items").get(0).get("data").has("desk")).isFalse();
        assertThat(list.get("items").get(0).get("data").has("shelves")).isFalse();
        assertThat(list.toString()).doesNotContain("Private " + t);

        JsonNode schema = read(pub("/cms/api/types/test-author").andExpect(status().isOk()));
        List<String> keys = new ArrayList<>();
        schema.get("fields").forEach(f -> keys.add(f.get("key").asText()));
        assertThat(keys).contains("name").doesNotContain("desk", "shelves");

        // Filtering or sorting on them answers exactly as for a field that doesn't exist.
        pub(CONTENT + "test-author?desk=" + plain).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.desk").value("unknown filter"));
        pub(CONTENT + "test-author?sort=desk").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.sort").value("cannot sort by 'desk'"));
        pub(CONTENT + "test-author?sort=-desk").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.sort").value("cannot sort by 'desk'"));
        // The admin list still filters and sorts on them.
        send(get(ADMIN + "test-author/items?desk=" + plain + "&sort=desk")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].id").value(id));
    }

    @Test
    void extensionLinksToItemsOfPrivateTypesDoNotLeak() throws Exception {
        String t = token();
        long plain = read(body(post(ADMIN + "test-plain/items"), "{\"data\":{\"label\":\"Sponsor " + t + "\"}}")
                .andExpect(status().isCreated())).get("id").asLong();
        long id = publish(newPost("Sponsored " + t, t, ",\"metaDescription\":\"seo\",\"sponsor\":" + plain));

        // sponsor is declared by the post's extension (TestPostSeo); the admin shows it like the post's own fields.
        send(get(ADMIN + "test-post/items/" + id)).andExpect(jsonPath("$.data.sponsor.id").value(plain));
        JsonNode one = read(pub(CONTENT + "test-post?tags=" + t).andExpect(status().isOk())).get("items").get(0);
        assertThat(one.get("id").asLong()).isEqualTo(id);
        assertThat(one.get("data").has("metaDescription")).isTrue();
        assertThat(one.get("data").has("sponsor")).isFalse();
        assertThat(one.toString()).doesNotContain("Sponsor " + t);

        JsonNode schema = read(pub("/cms/api/types/test-post").andExpect(status().isOk()));
        List<String> keys = new ArrayList<>();
        schema.get("fields").forEach(f -> keys.add(f.get("key").asText()));
        assertThat(keys).contains("metaDescription").doesNotContain("sponsor");

        pub(CONTENT + "test-post?sponsor=" + plain).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.sponsor").value("unknown filter"));
        pub(CONTENT + "test-post?sort=sponsor").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.sort").value("cannot sort by 'sponsor'"));
        send(get(ADMIN + "test-post/items?sponsor=" + plain + "&sort=sponsor")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].id").value(id));
    }

    @Test
    void publicListsSkipADefaultSortKeyThatIsNotPublic() throws Exception {
        String t = token();
        long early = plain("Aaa " + t);
        long late = plain("Zzz " + t);
        // test-author's default sort is "desk,-updatedAt", and desk links to test-plain (not public). The first
        // author has the desk that sorts first, the second is the newest.
        String name = "Sorted" + t;
        long first = authorWithDesk(name, early);
        long second = authorWithDesk(name, late);

        // Admin: the whole default, so by the desk's label first.
        send(get(ADMIN + "test-author/items?name=" + name)).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].id").value(first)).andExpect(jsonPath("$.items[1].id").value(second));
        // Public: desk is left out, so the rest of the default applies (newest first).
        pub(CONTENT + "test-author?name=" + name).andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].id").value(second)).andExpect(jsonPath("$.items[1].id").value(first));
    }

    private long plain(String label) throws Exception {
        return read(body(post(ADMIN + "test-plain/items"), "{\"data\":{\"label\":\"" + label + "\"}}")
                .andExpect(status().isCreated())).get("id").asLong();
    }

    private long authorWithDesk(String name, long desk) throws Exception {
        return read(body(post(ADMIN + "test-author/items"), "{\"data\":{\"name\":\"" + name + "\",\"desk\":" + desk
                + "}}").andExpect(status().isCreated())).get("id").asLong();
    }

    @Test
    void typeSchemaShape() throws Exception {
        pub("/cms/api/types/test-post")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.apiId").value("test-post"))
                .andExpect(jsonPath("$.name").value("Test post"))
                .andExpect(jsonPath("$.titleFieldKey").value("title"))
                .andExpect(jsonPath("$.fields[?(@.key == 'metaDescription')].type").value("text"))
                .andExpect(jsonPath("$.fields[?(@.key == 'author')].type").value("link"))
                .andExpect(jsonPath("$.fields[?(@.key == 'author')].options.target").value("test-author"))
                .andExpect(jsonPath("$.fields[?(@.key == 'related')].type").value("links"))
                .andExpect(jsonPath("$.fields[?(@.key == 'category')].options.values[0]").value("NEWS"))
                .andExpect(jsonPath("$.fields[?(@.key == 'title')].required").value(true))
                .andExpect(jsonPath("$.fields[?(@.key == 'title')].label").exists())
                // the public view leaves the text limit out
                .andExpect(jsonPath("$.fields[?(@.key == 'title')].options.maxLength").isEmpty());
        pub("/cms/api/types/test-author").andExpect(status().isOk()).andExpect(jsonPath("$.apiId").value("test-author"));
    }

    @Test
    void repeaterSchemaFollowsThePublicRules() throws Exception {
        JsonNode type = read(pub("/cms/api/types/test-post").andExpect(status().isOk()));

        JsonNode sections = field(type.get("fields"), "sections");
        assertThat(sections.get("type").asString()).isEqualTo("repeater");
        assertThat(sections.get("options"))
                .isEqualTo(json.readTree("{\"records\":[\"gallery\",\"notice\",\"text\"],\"mixed\":true}"));
        JsonNode records = type.get("records");
        assertThat(records.propertyNames()).containsExactlyInAnyOrder("gallery", "notice", "text", "test-author-link");
        assertThat(records.get("gallery").get("label").asString()).isEqualTo("Test gallery");
        // As a public field: no help, list or filter settings, and no text limit.
        assertThat(field(records.get("test-author-link").get("fields"), "label")).isEqualTo(json.readTree(
                "{\"key\":\"label\",\"label\":\"Label\",\"type\":\"text\",\"required\":true,\"options\":{}}"));
        // desk links to test-plain, which the public API doesn't serve.
        assertThat(records.get("notice").get("fields")).extracting(f -> f.get("key").asString())
                .contains("text", "about", "linkText").doesNotContain("desk");
        pub("/cms/api/types/test-author").andExpect(jsonPath("$.records.test-author-link").exists())
                .andExpect(jsonPath("$.records.length()").value(1));
    }

    @Test
    void repeaterValuesInThePublicShape() throws Exception {
        String t = token();
        long media = upload();
        long desk = plain("Desk " + t);
        long id = newPost("Parts " + t, t, ",\"sections\":["
                + "{\"_type\":\"text\",\"_id\":\"a\",\"heading\":\"First\"},"
                + "{\"_type\":\"gallery\",\"_id\":\"b\",\"images\":[" + media + "]},"
                + "{\"_type\":\"notice\",\"_id\":\"c\",\"text\":\"Look\",\"desk\":" + desk + "}]");
        publish(id);
        String stored = jdbc.queryForObject("select sections from test_post where id = ?", String.class, id);
        assertThat(stored).contains("\"_refs\"");
        jdbc.update("update test_post set sections = ? where id = ?",
                stored.replaceFirst("\\[", "[{\"_type\":\"gone\",\"_id\":\"z\",\"secret\":\"HIDDEN\"},"), id);

        JsonNode one = read(pub(CONTENT + "test-post/parts-" + t).andExpect(status().isOk()));
        JsonNode sections = one.get("data").get("sections");
        assertThat(sections).extracting(s -> s.get("_type").asString()).containsExactly("text", "gallery", "notice");
        assertThat(sections).extracting(s -> s.get("_id").asString()).containsExactly("a", "b", "c");
        assertThat(sections.get(1).get("images").get(0).get("url").asString()).endsWith("/" + media + "/tiny.png");
        assertThat(sections.get(2).has("desk")).isFalse();
        assertThat(one.toString()).doesNotContain("_refs").doesNotContain("_unknown").doesNotContain("HIDDEN");
    }

    @Test
    void repeatersCannotBeFilteredOrSorted() throws Exception {
        pub(CONTENT + "test-post?sections=text").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.sections").value("unknown filter"));
        pub(CONTENT + "test-post?sort=sections").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.sort").value("cannot sort by 'sections'"));
    }

    private static JsonNode field(JsonNode fields, String key) {
        for (JsonNode f : fields) {
            if (f.get("key").asString().equals(key)) {
                return f;
            }
        }
        throw new AssertionError("no field " + key + " in " + fields);
    }

    @Test
    void filtersAndSortThroughQuery() throws Exception {
        String t = token();
        long a = publish(newPost("Alpha " + t, t, ",\"featured\":true,\"views\":5,\"category\":\"DEV\""));
        long b = publish(newPost("Bravo " + t, t, ",\"featured\":false,\"views\":9,\"category\":\"NEWS\""));
        long c = publish(newPost("Charlie " + t, t, ",\"featured\":true,\"views\":1,\"category\":\"NEWS\""));
        String base = CONTENT + "test-post?tags=" + t;

        pub(base + "&sort=title").andExpect(jsonPath("$.items[0].id").value(a)).andExpect(jsonPath("$.items[2].id").value(c));
        pub(base + "&sort=-views").andExpect(jsonPath("$.items[0].id").value(b));
        pub(base + "&sort=views").andExpect(jsonPath("$.items[0].id").value(c));
        pub(base + "&featured=true&sort=title").andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[1].id").value(c));
        pub(base + "&category=DEV").andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].id").value(a));
        pub(base + "&views=9").andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].id").value(b));
        // paging: the total ignores offset and limit; a limit above the maximum is capped, not an error
        pub(base + "&sort=title&offset=1&limit=1").andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].id").value(b));
        pub(base + "&limit=1000").andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(3));
        pub(base + "&offset=99").andExpect(jsonPath("$.items.length()").value(0)).andExpect(jsonPath("$.total").value(3));
    }

    @Test
    void unknownFilterIs400() throws Exception {
        pub(CONTENT + "test-post?nonsense=1").andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.errors.nonsense").exists());
        // internalNote has no @CmsField, so it is not a filter either
        pub(CONTENT + "test-post?internalNote=x").andExpect(status().isBadRequest());
        // a field of a type that cannot be filtered or sorted
        pub(CONTENT + "test-post?body=x").andExpect(status().isBadRequest());
        pub(CONTENT + "test-post?sort=body").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.sort").exists());
    }

    @Test
    void badQueryValuesAre400() throws Exception {
        pub(CONTENT + "test-post?views=abc").andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.views").exists());
        pub(CONTENT + "test-post?featured=maybe").andExpect(status().isBadRequest());
        pub(CONTENT + "test-post?eventDate=x").andExpect(status().isBadRequest());
        pub(CONTENT + "test-post?limit=0").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.limit").value("must be at least 1"));
        pub(CONTENT + "test-post?limit=abc").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.limit").value("must be a whole number"));
        pub(CONTENT + "test-post?offset=-1").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.offset").value("must not be negative"));
        pub(CONTENT + "test-post?offset=abc").andExpect(status().isBadRequest());
    }

    @Nested
    @TestPropertySource(properties = "aquila.cms.public-base-url=https://cdn.example.com")
    class WithBaseUrl {
        @Test
        void mediaExpandedAndAbsoluteWithBaseUrl() throws Exception {
            String t = token();
            long media = upload();
            publish(newPost("Pic " + t, t, ",\"cover\":" + media + ",\"gallery\":[" + media + "]"));

            JsonNode data = read(pub(CONTENT + "test-post/pic-" + t)).get("data");
            assertThat(data.get("cover").get("id").asLong()).isEqualTo(media);
            assertThat(data.get("cover").get("url").asString())
                    .isEqualTo("https://cdn.example.com/cms/media/" + media + "/tiny.png");
            assertThat(data.get("cover").get("mimeType").asString()).isEqualTo("image/png");
            assertThat(data.get("cover").has("filename")).isFalse();
            assertThat(data.get("cover").has("sizeBytes")).isFalse();
            assertThat(data.get("gallery")).hasSize(1);
        }
    }

    /** Uploads the tiny PNG through the admin API and returns the media id. */
    long upload() throws Exception {
        return uploadMedia(mvc, admin, json);
    }

    static long uploadMedia(MockMvc mvc, RequestPostProcessor admin, JsonMapper json) throws Exception {
        byte[] png = readFixture();
        var res = mvc.perform(multipart("/cms/api/admin/media")
                .file(new MockMultipartFile("file", "tiny.png", "image/png", png)).with(admin)).andReturn().getResponse();
        assertThat(res.getStatus()).as(res.getContentAsString()).isEqualTo(201);
        return json.readTree(res.getContentAsString()).get("id").asLong();
    }

    private static byte[] readFixture() throws IOException {
        return new ClassPathResource("media/tiny.png").getInputStream().readAllBytes();
    }
}
