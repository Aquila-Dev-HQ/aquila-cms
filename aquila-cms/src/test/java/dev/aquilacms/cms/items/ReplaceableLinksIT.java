package dev.aquilacms.cms.items;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The CMS over links and an extension whose Java type is a replaceable base: {@code TestMenu} and {@code TestPageSeo}
 * name only {@code TestPageBase}, and the host replaced its default page with {@code TestSitePage}. Nothing in those
 * classes says which table a link ends in; Aquila tells Hibernate at startup. Everything here goes through HTTP, so it
 * proves the whole path, from the form's schema to the rows.
 *
 * <p>Not {@code @Transactional}: every request commits like a real one. The tables are shared with other ITs, so each
 * test finds its rows by id or by a unique token in the title.
 */
@SpringBootTest(classes = TestHostApplication.class)
@AutoConfigureMockMvc
class ReplaceableLinksIT {

    static final String ADMIN = "/cms/api/admin/types/";
    static final String PAGES = ADMIN + "test-page/items";
    static final String MENUS = ADMIN + "test-menu/items";
    static final String CONTENT = "/cms/api/content/";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    final JsonMapper json = JsonMapper.builder().build();
    RequestPostProcessor admin;

    @BeforeEach
    void login() throws Exception {
        admin = AdminSession.login(mvc);
    }

    @Test
    void typeSchemaShowsExtensionAndLinks() throws Exception {
        String f = "$.fields[?(@.key == '%s')]";
        send(get(ADMIN + "test-page"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publishable").value(true))
                .andExpect(jsonPath("$.sections.length()").value(2))
                .andExpect(jsonPath("$.sections[1].label").value("Test page seo"))
                .andExpect(jsonPath("$.sections[1].keys.length()").value(1))
                .andExpect(jsonPath("$.sections[1].keys[0]").value("metaDescription"))
                .andExpect(jsonPath(f.formatted("metaDescription") + ".options.maxLength").value(160))
                .andExpect(jsonPath(f.formatted("parent") + ".type").value("link"))
                .andExpect(jsonPath(f.formatted("parent") + ".options.target").value("test-page"));
        send(get(ADMIN + "test-menu"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(f.formatted("featured") + ".type").value("link"))
                .andExpect(jsonPath(f.formatted("featured") + ".options.target").value("test-page"))
                .andExpect(jsonPath(f.formatted("pages") + ".type").value("links"))
                .andExpect(jsonPath(f.formatted("pages") + ".options.target").value("test-page"));
    }

    @Test
    void createPageWithSeoCreatesExtensionRow() throws Exception {
        String t = token();
        long parent = page("Parent " + t, "");
        long id = page("Child " + t, ",\"metaDescription\":\"About " + t + "\",\"parent\":" + parent);

        send(get(PAGES + "/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.typeApiId").value("test-page"))
                .andExpect(jsonPath("$.data.metaDescription").value("About " + t))
                .andExpect(jsonPath("$.data.parent.id").value(parent))
                .andExpect(jsonPath("$.data.parent.title").value("Parent " + t));

        // The rows are in the replacement's table and in the extension's, under one id.
        assertThat(jdbc.queryForObject("select parent_id from test_site_page where id = ?", Long.class, id))
                .isEqualTo(parent);
        assertThat(jdbc.queryForObject("select meta_description from test_page_seo where id = ?", String.class, id))
                .isEqualTo("About " + t);
    }

    @Test
    void menuKeepsPageOrder() throws Exception {
        String t = token();
        long p1 = page("One " + t, "");
        long p2 = page("Two " + t, "");
        long menu = menu("Menu" + t, p1, p2, p1);

        JsonNode data = read(send(get(MENUS + "/" + menu)).andExpect(status().isOk())).get("data");
        assertThat(data.get("featured").get("id").asLong()).isEqualTo(p1);
        assertThat(ids(data.get("pages"))).containsExactly(p2, p1);

        // The link picker offers the active class's rows, sorted by title.
        JsonNode options = read(send(get(ADMIN + "test-page/options").param("q", t)).andExpect(status().isOk()));
        assertThat(ids(options)).containsExactly(p1, p2);
    }

    @Test
    void publishedPageEditIsPendingThenPublishApplies() throws Exception {
        String t = token();
        long id = page("Old " + t, ",\"metaDescription\":\"old seo\"");
        String slug = publish(id);

        body(put(PAGES + "/" + id), "{\"data\":{\"title\":\"New " + t + "\",\"metaDescription\":\"new seo\"}}")
                .andExpect(status().isOk());

        send(get(PAGES + "/" + id))
                .andExpect(jsonPath("$.hasPendingRevision").value(true))
                .andExpect(jsonPath("$.data.title").value("New " + t))
                .andExpect(jsonPath("$.data.metaDescription").value("new seo"));
        pub(CONTENT + "test-page/" + slug)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("Old " + t))
                .andExpect(jsonPath("$.data.metaDescription").value("old seo"));

        publish(id);

        send(get(PAGES + "/" + id)).andExpect(jsonPath("$.hasPendingRevision").value(false));
        pub(CONTENT + "test-page/" + slug)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("New " + t))
                .andExpect(jsonPath("$.data.metaDescription").value("new seo"));
    }

    @Test
    void linkedPageCannotBeDeletedPermanently() throws Exception {
        String t = token();
        long p1 = page("Linked " + t, ",\"metaDescription\":\"seo\"");
        long p2 = page("Other " + t, "");
        long menu = menu("Menu" + t, p1, p2, p1);

        // No foreign key guards the menu's columns, so only the CMS's own search through the metamodel can object.
        // Pages have no trash (not SoftDeletable), so a plain DELETE is already the permanent one.
        send(delete(PAGES + "/" + p1))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Can't delete Linked " + t + ": 1 test menu refers to it."));
        assertThat(seoRows(p1)).isEqualTo(1);

        // Each of the two fields blocks on its own: first only the list holds the page, then only the single link.
        updateMenu(menu, "Menu" + t, null, p2, p1);
        send(delete(PAGES + "/" + p1)).andExpect(status().isConflict());
        updateMenu(menu, "Menu" + t, p1, p2);
        send(delete(PAGES + "/" + p1)).andExpect(status().isConflict());

        updateMenu(menu, "Menu" + t, null, p2);
        send(delete(PAGES + "/" + p1)).andExpect(status().isNoContent());
        send(get(PAGES + "/" + p1)).andExpect(status().isNotFound());
        assertThat(seoRows(p1)).isZero();
    }

    @Test
    void publicApiServesMenuLinks() throws Exception {
        String t = token();
        long first = page("First " + t, "");
        long draft = page("Draft " + t, "");
        long last = page("Last " + t, ",\"parent\":" + first);
        publish(first);
        String lastSlug = publish(last);
        menu("Menu" + t, first, last, draft, first);

        JsonNode list = read(pub(CONTENT + "test-menu?title=Menu" + t).andExpect(status().isOk()));
        assertThat(list.get("total").asInt()).isEqualTo(1);
        JsonNode data = list.get("items").get(0).get("data");
        assertThat(data.get("featured").get("id").asLong()).isEqualTo(first);
        assertThat(ids(data.get("pages"))).containsExactly(last, first);
        assertThat(data.get("pages").get(0).get("slug").asString()).isEqualTo(lastSlug);
        assertThat(list.toString()).doesNotContain("Draft " + t);

        pub(CONTENT + "test-page/" + lastSlug).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.parent.id").value(first));

        JsonNode schema = read(pub("/cms/api/types/test-page").andExpect(status().isOk()));
        List<String> keys = new ArrayList<>();
        schema.get("fields").forEach(f -> keys.add(f.get("key").asString()));
        assertThat(keys).contains("metaDescription", "parent");
    }

    // --- helpers ---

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

    private ResultActions pub(String url) throws Exception {
        return mvc.perform(get(url)); // no admin session: this is the anonymous public API
    }

    private JsonNode read(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }

    /** Creates a draft page; {@code extra} is more JSON members ("," first) or empty. */
    private long page(String title, String extra) throws Exception {
        return read(body(post(PAGES), "{\"data\":{\"title\":\"" + title + "\"" + extra + "}}")
                .andExpect(status().isCreated())).get("id").asLong();
    }

    /** Publishes the page and returns its slug. */
    private String publish(long page) throws Exception {
        return read(send(post(PAGES + "/" + page + "/publish")).andExpect(status().isOk()))
                .get("publication").get("slug").asString();
    }

    private long menu(String title, Long featured, Long... pages) throws Exception {
        return read(body(post(MENUS), menuJson(title, featured, pages)).andExpect(status().isCreated()))
                .get("id").asLong();
    }

    private void updateMenu(long id, String title, Long featured, Long... pages) throws Exception {
        body(put(MENUS + "/" + id), menuJson(title, featured, pages)).andExpect(status().isOk());
    }

    private static String menuJson(String title, Long featured, Long... pages) {
        return "{\"data\":{\"title\":\"" + title + "\",\"featured\":" + featured + ",\"pages\":" + List.of(pages)
                + "}}";
    }

    private static List<Long> ids(JsonNode items) {
        List<Long> out = new ArrayList<>();
        items.forEach(i -> out.add(i.get("id").asLong()));
        return out;
    }

    private int seoRows(long id) {
        return jdbc.queryForObject("select count(*) from test_page_seo where id = ?", Integer.class, id);
    }
}
