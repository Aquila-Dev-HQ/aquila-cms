package dev.aquilacms.cms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.testhost.TestHostApplication;
import dev.aquilacms.cms.support.AdminSession;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The admin item API end to end through MockMvc. Not {@code @Transactional}: every request commits like a real one.
 * The tables are shared with other ITs, so each test finds its rows through a unique title token.
 */
@SpringBootTest(classes = TestHostApplication.class)
@AutoConfigureMockMvc
class ItemAdminIT {

    static final String BASE = "/cms/api/admin/types/";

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

    private ResultActions send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder b)
            throws Exception {
        return mvc.perform(b.with(admin));
    }

    private ResultActions body(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder b,
            String body) throws Exception {
        return send(b.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private JsonNode read(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private long createPost(String title) throws Exception {
        return read(body(post(BASE + "test-post/items"), "{\"data\":{\"title\":\"" + title + "\"}}")
                .andExpect(status().isCreated())).get("id").asLong();
    }

    private long createAuthor(String name) throws Exception {
        return read(body(post(BASE + "test-author/items"), "{\"data\":{\"name\":\"" + name + "\"}}")
                .andExpect(status().isCreated())).get("id").asLong();
    }

    @Test
    void itemLifeCycleRoundTrip() throws Exception {
        String t = token();
        long author = createAuthor("Author " + t);

        // create (with a link, which is a lazy relation the response must be able to read)
        ResultActions created = body(post(BASE + "test-post/items"),
                "{\"data\":{\"title\":\"First " + t + "\",\"author\":" + author + "}}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.typeApiId").value("test-post"))
                .andExpect(jsonPath("$.title").value("First " + t))
                .andExpect(jsonPath("$.data.title").value("First " + t))
                .andExpect(jsonPath("$.data.author").exists())
                .andExpect(jsonPath("$.publication.status").value("DRAFT"))
                .andExpect(jsonPath("$.publication.slug").value("first-" + t))
                .andExpect(jsonPath("$.hasPendingRevision").value(false))
                .andExpect(jsonPath("$.trashed").value(false))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.updatedAt").exists());
        long id = read(created).get("id").asLong();
        String item = BASE + "test-post/items/" + id;

        send(get(item)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));

        body(put(item), "{\"data\":{\"title\":\"Second " + t + "\",\"author\":" + author + "}}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Second " + t))
                .andExpect(jsonPath("$.publication.status").value("DRAFT"));

        send(post(item + "/publish")).andExpect(status().isOk())
                .andExpect(jsonPath("$.publication.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.publication.publishedAt").exists());

        // editing a published item keeps a pending revision; the response is the working copy, read after the
        // service returned (its author is a lazy relation of a detached copy)
        body(put(item), "{\"data\":{\"title\":\"Edited " + t + "\",\"author\":" + author + "}}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Edited " + t))
                .andExpect(jsonPath("$.data.author").exists())
                .andExpect(jsonPath("$.hasPendingRevision").value(true))
                .andExpect(jsonPath("$.publication.status").value("PUBLISHED"));
        send(get(item)).andExpect(jsonPath("$.title").value("Edited " + t))
                .andExpect(jsonPath("$.data.author").exists())
                .andExpect(jsonPath("$.hasPendingRevision").value(true));

        send(post(item + "/discard")).andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Second " + t))
                .andExpect(jsonPath("$.hasPendingRevision").value(false));

        send(post(item + "/unpublish")).andExpect(status().isOk())
                .andExpect(jsonPath("$.publication.status").value("DRAFT"));

        send(delete(item)).andExpect(status().isNoContent());
        send(get(item)).andExpect(status().isOk()).andExpect(jsonPath("$.trashed").value(true));

        send(post(item + "/restore")).andExpect(status().isOk()).andExpect(jsonPath("$.trashed").value(false));

        send(delete(item)).andExpect(status().isNoContent());
        send(delete(item).param("permanent", "true")).andExpect(status().isNoContent());
        send(get(item)).andExpect(status().isNotFound());
    }

    @Test
    void discardWithoutRevisionIs409AndMissingItemIs404() throws Exception {
        long id = createPost("Plain " + token());
        send(post(BASE + "test-post/items/" + id + "/discard")).andExpect(status().isConflict());
        send(post(BASE + "test-post/items/999999/publish")).andExpect(status().isNotFound());
        send(get(BASE + "test-post/items/999999")).andExpect(status().isNotFound());
        // an id of another type is not found either
        send(delete(BASE + "test-post/items/" + id).param("permanent", "true")).andExpect(status().isConflict());
    }

    @Test
    void createInvalidIs400WithErrors() throws Exception {
        body(post(BASE + "test-post/items"), "{\"data\":{\"title\":\"\"}}")
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.errors.title").exists());
        body(post(BASE + "test-post/items"), "{\"data\":{\"title\":\"x\",\"nope\":1}}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.nope").exists());
    }

    @Test
    void slugCollisionIs400AlreadyInUse() throws Exception {
        String t = token();
        body(post(BASE + "test-post/items"), "{\"slug\":\"s-" + t + "\",\"data\":{\"title\":\"A\"}}")
                .andExpect(status().isCreated());
        body(post(BASE + "test-post/items"), "{\"slug\":\"s-" + t + "\",\"data\":{\"title\":\"B\"}}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.slug").value("already in use"));
    }

    @Test
    void listUsesQueryParams() throws Exception {
        String t = token();
        long a = createPost("Alpha " + t);
        long b = createPost("Bravo " + t);
        long c = createPost("Charlie " + t);
        send(post(BASE + "test-post/items/" + b + "/publish")).andExpect(status().isOk());
        send(delete(BASE + "test-post/items/" + c)).andExpect(status().isNoContent());
        body(put(BASE + "test-post/items/" + a), "{\"data\":{\"title\":\"Alpha " + t + "\",\"featured\":true}}")
                .andExpect(status().isOk());

        // q + default status ANY: the trashed one is left out
        send(get(BASE + "test-post/items").param("q", t).param("sort", "title"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].title").value("Alpha " + t))
                .andExpect(jsonPath("$.items[1].title").value("Bravo " + t))
                .andExpect(jsonPath("$.items[0].typeApiId").value("test-post"));
        send(get(BASE + "test-post/items").param("q", t).param("sort", "-title"))
                .andExpect(jsonPath("$.items[0].title").value("Bravo " + t));

        send(get(BASE + "test-post/items").param("q", t).param("status", "PUBLISHED"))
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].id").value(b));
        send(get(BASE + "test-post/items").param("q", t).param("status", "DRAFT"))
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].id").value(a));
        send(get(BASE + "test-post/items").param("q", t).param("status", "TRASHED"))
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].id").value(c))
                .andExpect(jsonPath("$.items[0].trashed").value(true));

        // any other parameter is a filter
        send(get(BASE + "test-post/items").param("q", t).param("featured", "true"))
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.items[0].id").value(a));

        // paging: the total ignores offset and limit
        send(get(BASE + "test-post/items").param("q", t).param("sort", "title").param("offset", "1").param("limit", "1"))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].title").value("Bravo " + t));

        // a pending revision shows in the list
        body(put(BASE + "test-post/items/" + b), "{\"data\":{\"title\":\"Bravo " + t + " 2\"}}").andExpect(status().isOk());
        send(get(BASE + "test-post/items").param("q", t).param("status", "PUBLISHED"))
                .andExpect(jsonPath("$.items[0].hasPendingRevision").value(true));

        // bad values are 400s, never 500s
        send(get(BASE + "test-post/items").param("status", "xyz")).andExpect(status().isBadRequest());
        send(get(BASE + "test-post/items").param("limit", "0")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.limit").exists());
        send(get(BASE + "test-post/items").param("offset", "abc")).andExpect(status().isBadRequest());
        send(get(BASE + "test-post/items").param("nonsense", "1")).andExpect(status().isBadRequest());
        send(get(BASE + "test-post/items").param("sort", "body")).andExpect(status().isBadRequest());
    }

    @Test
    void optionsSearchesTitles() throws Exception {
        String t = token();
        long z = createAuthor("Zed " + t);
        long m = createAuthor("Mia " + t);
        long gone = createAuthor("Gone " + t);
        createAuthor("Other " + token());
        send(delete(BASE + "test-author/items/" + gone)).andExpect(status().isNoContent());

        send(get(BASE + "test-author/options").param("q", t))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(m))
                .andExpect(jsonPath("$[0].title").value("Mia " + t))
                .andExpect(jsonPath("$[1].id").value(z));
        send(get(BASE + "test-author/options").param("q", t).param("limit", "1"))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void bulkPublishReportsPerItem() throws Exception {
        String t = token();
        long valid = createPost("Valid " + t);
        // Inserted directly so the empty title bypasses validation.
        jdbc.update("insert into test_post (created_at, updated_at, title, status) values (now(), now(), '', 'DRAFT')");
        long invalid = jdbc.queryForObject("select max(id) from test_post where title = ''", Long.class);
        // An author whose id is not also a test_post id, so "not found" really means "another type".
        long author = createAuthor("A " + t);
        while (jdbc.queryForObject("select count(*) from test_post where id = ?", Long.class, author) > 0) {
            author = createAuthor("A " + t);
        }
        assertThat(author).isNotIn(valid, invalid);

        String ids = "[" + valid + "," + invalid + ",999999," + author + "]";
        ResultActions r = body(post(BASE + "test-post/bulk"), "{\"action\":\"publish\",\"ids\":" + ids + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.succeeded.length()").value(1))
                .andExpect(jsonPath("$.succeeded[0]").value(valid))
                .andExpect(jsonPath("$.failed.length()").value(3));
        JsonNode failed = read(r).get("failed");
        List<String> errors = new ArrayList<>();
        for (JsonNode f : failed) {
            if (f.get("id").asLong() == invalid) {
                assertThat(f.get("error").asString()).startsWith("Title: ");
            } else {
                assertThat(f.get("id").asLong()).isIn(999999L, author);
                assertThat(f.get("error").asString()).isEqualTo("not found");
            }
            errors.add(f.get("error").asString());
        }
        assertThat(errors).hasSize(3);
        send(get(BASE + "test-post/items/" + valid)).andExpect(jsonPath("$.publication.status").value("PUBLISHED"));
        send(get(BASE + "test-post/items/" + invalid)).andExpect(jsonPath("$.publication.status").value("DRAFT"));
    }

    @Test
    void bulkDeleteTrashesAndReportsBlocked() throws Exception {
        String t = token();
        long free = createPost("Free " + t);
        long referenced = createAuthor("Ref " + t);
        // A post that links the author blocks deleting the author for good, but not trashing it.
        body(post(BASE + "test-post/items"),
                "{\"data\":{\"title\":\"Linker " + t + "\",\"author\":" + referenced + "}}").andExpect(status().isCreated());

        body(post(BASE + "test-post/bulk"), "{\"action\":\"delete\",\"ids\":[" + free + "]}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.succeeded[0]").value(free));
        send(get(BASE + "test-post/items/" + free)).andExpect(jsonPath("$.trashed").value(true));

        body(post(BASE + "test-author/bulk"), "{\"action\":\"delete\",\"ids\":[" + referenced + "]}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.succeeded[0]").value(referenced));
        body(post(BASE + "test-author/bulk"), "{\"action\":\"deletePermanently\",\"ids\":[" + referenced + "]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.succeeded.length()").value(0))
                .andExpect(jsonPath("$.failed[0].id").value(referenced))
                .andExpect(jsonPath("$.failed[0].title").value("Ref " + t))
                .andExpect(jsonPath("$.failed[0].error").isNotEmpty());

        body(post(BASE + "test-post/bulk"), "{\"action\":\"restore\",\"ids\":[" + free + "]}")
                .andExpect(jsonPath("$.succeeded[0]").value(free));
        send(get(BASE + "test-post/items/" + free)).andExpect(jsonPath("$.trashed").value(false));
        body(post(BASE + "test-post/bulk"), "{\"action\":\"delete\",\"ids\":[" + free + "]}").andExpect(status().isOk());
        body(post(BASE + "test-post/bulk"), "{\"action\":\"deletePermanently\",\"ids\":[" + free + "]}")
                .andExpect(jsonPath("$.succeeded[0]").value(free));
        send(get(BASE + "test-post/items/" + free)).andExpect(status().isNotFound());

        body(post(BASE + "test-post/bulk"), "{\"action\":\"explode\",\"ids\":[1]}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.action").exists());
    }

    @Test
    void csrfRequiredOnMutations() throws Exception {
        // logged in (session) but without the CSRF header: the security filter answers 403
        RequestPostProcessor sessionOnly = request -> {
            admin.postProcessRequest(request);
            request.removeHeader("X-CMS-XSRF-TOKEN");
            return request;
        };
        mvc.perform(post(BASE + "test-post/items").with(sessionOnly).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"data\":{\"title\":\"x\"}}"))
                .andExpect(status().isForbidden());
        mvc.perform(post(BASE + "test-post/bulk").with(sessionOnly).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"publish\",\"ids\":[]}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete(BASE + "test-post/items/1").with(sessionOnly)).andExpect(status().isForbidden());
        // and without login at all
        mvc.perform(get(BASE + "test-post/items")).andExpect(status().isUnauthorized());
    }

    @Test
    void bulkTrashAndRestoreWorkOnInvalidRowsAndUnpublishIs400() throws Exception {
        String t = token();
        long ok = createPost("Fine " + t);
        jdbc.update("insert into test_post (created_at, updated_at, title, status) values (now(), now(), '', 'DRAFT')");
        long invalid = jdbc.queryForObject("select max(id) from test_post where title = ''", Long.class);

        body(post(BASE + "test-post/bulk"), "{\"action\":\"delete\",\"ids\":[" + ok + "," + invalid + "]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.succeeded.length()").value(2))
                .andExpect(jsonPath("$.failed.length()").value(0));
        send(get(BASE + "test-post/items/" + invalid)).andExpect(jsonPath("$.trashed").value(true));

        body(post(BASE + "test-post/bulk"), "{\"action\":\"restore\",\"ids\":[" + ok + "," + invalid + "]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.succeeded.length()").value(2));
        send(get(BASE + "test-post/items/" + invalid)).andExpect(jsonPath("$.trashed").value(false));

        // A published row that is invalid cannot be unpublished: 400 with the field errors, not a 500.
        jdbc.update("update test_post set status = 'PUBLISHED', published_at = now(), slug = ? where id = ?",
                "bad-" + t, invalid);
        send(post(BASE + "test-post/items/" + invalid + "/unpublish"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.title").exists());
        send(delete(BASE + "test-post/items/" + invalid)).andExpect(status().isNoContent());
    }

    @Test
    void recordsAreSavedAndShown() throws Exception {
        String t = token();
        long author = createAuthor("Author " + t);
        jdbc.update("insert into cms_media_asset (created_at, updated_at, filename, stored_path, mime_type, size_bytes)"
                + " values (now(), now(), ?, ?, 'image/png', 1)", t + ".png", "x/" + t);
        long image = jdbc.queryForObject("select id from cms_media_asset where stored_path = ?", Long.class, "x/" + t);

        long id = read(body(post(BASE + "test-post/items"), "{\"data\":{\"title\":\"Records " + t + "\",\"sections\":["
                + "{\"_type\":\"text\",\"_id\":\"mine\",\"heading\":\"Hello\",\"tone\":\"CALM\"},"
                + "{\"_type\":\"gallery\",\"images\":[" + image + "],\"photographer\":" + author + ","
                + "\"links\":[{\"label\":\"Site\",\"url\":\"https://e.org\"}]}]}}")
                .andExpect(status().isCreated())).get("id").asLong();

        send(get(BASE + "test-post/items/" + id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sections.length()").value(2))
                .andExpect(jsonPath("$.data.sections[0]._type").value("text"))
                .andExpect(jsonPath("$.data.sections[0]._id").value("mine"))
                .andExpect(jsonPath("$.data.sections[0].heading").value("Hello"))
                .andExpect(jsonPath("$.data.sections[1]._type").value("gallery"))
                .andExpect(jsonPath("$.data.sections[1]._id").isNotEmpty())
                .andExpect(jsonPath("$.data.sections[1].images[0].id").value(image))
                .andExpect(jsonPath("$.data.sections[1].images[0].mimeType").value("image/png"))
                .andExpect(jsonPath("$.data.sections[1].photographer.title").value("Author " + t))
                .andExpect(jsonPath("$.data.sections[1].links[0]._type").value("test-author-link"));
    }

    @Test
    void errorsInRecordsNameTheirPlace() throws Exception {
        body(post(BASE + "test-post/items"), "{\"data\":{\"title\":\"Bad\",\"sections\":["
                + "{\"_type\":\"text\",\"heading\":5},"
                + "{\"_type\":\"gallery\",\"links\":[{\"label\":\"\",\"url\":\"u\"}]},{\"_type\":\"gone\"}]}}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors['sections[0].heading']").value("must be text"))
                .andExpect(jsonPath("$.errors['sections[1].links[0].label']").value("must not be blank"))
                .andExpect(jsonPath("$.errors['sections[2]']").value("unknown record type 'gone'"));
    }

    @Test
    void aListOfRecordsCannotBeFilteredOrSorted() throws Exception {
        send(get(BASE + "test-post/items").param("sections", "text")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.sections").value("unknown filter"));
        send(get(BASE + "test-post/items").param("sort", "sections")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.sort").value("cannot sort by 'sections'"));
    }

    /** The whole way of a record whose class has gone: shown, sent back as JSON, and stored as it was. */
    @Test
    void aRecordWithoutAClassSurvivesASaveThroughTheAdmin() throws Exception {
        long id = createPost("Gone " + token());
        String stored = "[{\"_type\":\"gone\",\"_id\":\"g1\",\"price\":12345678901234567890.25,"
                + "\"_refs\":{\"media\":[12]}}]";
        jdbc.update("update test_post set sections = ? where id = ?", stored, id);
        String item = BASE + "test-post/items/" + id;

        JsonNode sections = read(send(get(item)).andExpect(jsonPath("$.data.sections[0]._unknown").value(true))
                .andExpect(jsonPath("$.data.sections[0]._refs").doesNotExist())).get("data").get("sections");
        body(put(item), "{\"data\":{\"title\":\"Changed\",\"sections\":" + sections + "}}").andExpect(status().isOk());

        assertThat(jdbc.queryForObject("select sections from test_post where id = ?", String.class, id))
                .isEqualTo(stored);
        body(put(item), "{\"data\":{\"title\":\"Changed\",\"sections\":[]}}").andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select sections from test_post where id = ?", String.class, id)).isNull();
    }
}
