package dev.aquilacms.cms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.testhost.TestHostApplication;
import dev.aquilacms.cms.support.AdminSession;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * A host may configure Jackson globally, e.g. snake_case property names for its own API. The CMS JSON contract
 * (camelCase) must not change because of that: the DTOs name every property explicitly with @JsonProperty.
 */
@SpringBootTest(classes = TestHostApplication.class,
        properties = "spring.jackson.property-naming-strategy=SNAKE_CASE")
@AutoConfigureMockMvc
class HostJacksonNamingIT {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    @Test
    void cmsJsonStaysCamelCaseUnderASnakeCaseHost() throws Exception {
        RequestPostProcessor admin = AdminSession.login(mvc);

        mvc.perform(get("/cms/api/admin/types/test-post").with(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.titleFieldKey").value("title"))
                .andExpect(jsonPath("$.softDeletable").value(true))
                .andExpect(jsonPath("$.title_field_key").doesNotExist());

        mvc.perform(post("/cms/api/admin/types/test-post/items").with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"data\":{\"title\":\"Snake\"}}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.typeApiId").value("test-post"))
                .andExpect(jsonPath("$.hasPendingRevision").value(false))
                .andExpect(jsonPath("$.publication.publishedAt").isEmpty())
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.updatedAt").exists())
                .andExpect(jsonPath("$.has_pending_revision").doesNotExist())
                .andExpect(jsonPath("$.created_at").doesNotExist());

        mvc.perform(get("/cms/api/admin/types/test-post/items").with(admin).param("q", "Snake"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").exists())
                .andExpect(jsonPath("$.items[0].typeApiId").value("test-post"));
    }

    @Test
    void publicApiStaysCamelCaseUnderASnakeCaseHost() throws Exception {
        RequestPostProcessor admin = AdminSession.login(mvc);
        String title = "Snake public";
        String id = JsonPath.read(mvc.perform(post("/cms/api/admin/types/test-post/items").with(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"data\":{\"title\":\"" + title + "\"}}"))
                .andReturn().getResponse().getContentAsString(), "$.id").toString();
        mvc.perform(post("/cms/api/admin/types/test-post/items/" + id + "/publish").with(admin))
                .andExpect(status().isOk());

        mvc.perform(get("/cms/api/content/test-post").param("sort", "-publishedAt").param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].publishedAt").exists())
                .andExpect(jsonPath("$.items[0].updatedAt").exists())
                .andExpect(jsonPath("$.items[0].published_at").doesNotExist());
        mvc.perform(get("/cms/api/types/test-post"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.titleFieldKey").value("title"))
                .andExpect(jsonPath("$.title_field_key").doesNotExist());
    }

    /**
     * Records are stored in a column and served as maps. Their keys are the CMS's ({@code _type}) and the Java field
     * names, whatever the host's naming strategy says.
     */
    @Test
    void recordKeysStayTheSameUnderASnakeCaseHost() throws Exception {
        RequestPostProcessor admin = AdminSession.login(mvc);
        String created = mvc.perform(post("/cms/api/admin/types/test-post/items").with(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"data\":{\"title\":\"Snake records\",\"sections\":[{\"_type\":\"notice\","
                                + "\"_id\":\"n1\",\"text\":\"Look\",\"linkText\":\"Here\"}]}}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.sections[0]._type").value("notice"))
                .andExpect(jsonPath("$.data.sections[0]._id").value("n1"))
                .andExpect(jsonPath("$.data.sections[0].linkText").value("Here"))
                .andExpect(jsonPath("$.data.sections[0].link_text").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(created, "$.id");
        String slug = JsonPath.read(mvc.perform(post("/cms/api/admin/types/test-post/items/" + id + "/publish")
                .with(admin)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
                "$.publication.slug");

        assertThat(jdbc.queryForObject("select sections from test_post where id = ?", String.class, id))
                .contains("\"_type\":\"notice\"", "\"_id\":\"n1\"", "\"linkText\":\"Here\"");
        mvc.perform(get("/cms/api/content/test-post/" + slug))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sections[0]._type").value("notice"))
                .andExpect(jsonPath("$.data.sections[0].linkText").value("Here"))
                .andExpect(jsonPath("$.data.sections[0].link_text").doesNotExist());
        for (String url : new String[] {"/cms/api/admin/types/test-post", "/cms/api/types/test-post"}) {
            mvc.perform(get(url).with(admin))
                    .andExpect(jsonPath("$.records.notice.name").value("notice"))
                    .andExpect(jsonPath("$.records.notice.fields[?(@.key == 'linkText')]").isNotEmpty());
        }
    }
}
