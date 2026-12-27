package dev.aquilacms.cms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.testhost.TestHostApplication;
import dev.aquilacms.cms.support.AdminSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The type descriptions the admin app builds its forms from. */
@SpringBootTest(classes = TestHostApplication.class)
@AutoConfigureMockMvc
class TypeAdminIT {

    @Autowired MockMvc mvc;
    final JsonMapper json = JsonMapper.builder().build();
    RequestPostProcessor admin;

    @BeforeEach
    void login() throws Exception {
        admin = AdminSession.login(mvc);
    }

    @Test
    void listsTypesWithFieldsAndSections() throws Exception {
        String post = "$[?(@.apiId == 'test-post')]";
        mvc.perform(get("/cms/api/admin/types").with(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath(post + ".name").value("Test post"))
                .andExpect(jsonPath(post + ".titleFieldKey").value("title"))
                .andExpect(jsonPath(post + ".publishable").value(true))
                .andExpect(jsonPath(post + ".softDeletable").value(true))
                .andExpect(jsonPath(post + ".publicApi").value(true))
                .andExpect(jsonPath("$[?(@.apiId == 'test-author')].publishable").value(false))
                .andExpect(jsonPath("$[?(@.apiId == 'test-author')].publicApi").value(true))
                // sorted by plural label
                .andExpect(jsonPath("$[0].plural").value(org.hamcrest.Matchers.lessThanOrEqualTo("Test authors")));

        String f = "$.fields[?(@.key == '%s')]";
        mvc.perform(get("/cms/api/admin/types/test-post").with(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.apiId").value("test-post"))
                .andExpect(jsonPath(f.formatted("title") + ".type").value("text"))
                .andExpect(jsonPath(f.formatted("title") + ".required").value(true))
                .andExpect(jsonPath(f.formatted("title") + ".listed").value(true))
                .andExpect(jsonPath(f.formatted("title") + ".searchable").value(true))
                .andExpect(jsonPath(f.formatted("title") + ".label").value("Title"))
                .andExpect(jsonPath(f.formatted("title") + ".options.maxLength").value(200))
                .andExpect(jsonPath(f.formatted("summary") + ".type").value("longText"))
                .andExpect(jsonPath(f.formatted("summary") + ".options.maxLength").value(500))
                .andExpect(jsonPath(f.formatted("body") + ".type").value("richText"))
                .andExpect(jsonPath(f.formatted("body") + ".options[*]").isEmpty())
                .andExpect(jsonPath(f.formatted("views") + ".type").value("number"))
                .andExpect(jsonPath(f.formatted("views") + ".options.integer").value(true))
                .andExpect(jsonPath(f.formatted("views") + ".options.min").value(0))
                .andExpect(jsonPath(f.formatted("category") + ".type").value("select"))
                .andExpect(jsonPath(f.formatted("category") + ".filterable").value(true))
                .andExpect(jsonPath(f.formatted("category") + ".options.values[0]").value("NEWS"))
                .andExpect(jsonPath(f.formatted("category") + ".options.values[1]").value("DEV"))
                .andExpect(jsonPath(f.formatted("category") + ".options.labels.NEWS").value("News"))
                .andExpect(jsonPath(f.formatted("category") + ".options.labels.DEV").value("Dev"))
                .andExpect(jsonPath(f.formatted("author") + ".type").value("link"))
                .andExpect(jsonPath(f.formatted("author") + ".options.target").value("test-author"))
                .andExpect(jsonPath(f.formatted("related") + ".type").value("links"))
                .andExpect(jsonPath(f.formatted("related") + ".options.target").value("test-author"))
                .andExpect(jsonPath(f.formatted("metaDescription") + ".options.maxLength").value(160))
                .andExpect(jsonPath("$.sections[0].label").isEmpty())
                .andExpect(jsonPath("$.sections[0].keys[0]").value("title"))
                .andExpect(jsonPath("$.sections[1].label").value("Test post seo"))
                .andExpect(jsonPath("$.sections[1].keys[0]").value("metaDescription"));
    }

    @Test
    void describesRepeatersAndTheirRecordClasses() throws Exception {
        JsonNode type = json.readTree(mvc.perform(get("/cms/api/admin/types/test-post").with(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields[?(@.key == 'sections')].type").value("repeater"))
                .andExpect(jsonPath("$.fields[?(@.key == 'sections')].options.mixed").value(true))
                .andReturn().getResponse().getContentAsString());

        assertThat(field(type.get("fields"), "sections").get("options").get("records"))
                .extracting(JsonNode::asString).containsExactly("gallery", "notice", "text");
        JsonNode records = type.get("records");
        assertThat(records.propertyNames()).containsExactlyInAnyOrder("gallery", "notice", "text", "test-author-link");
        assertThat(records.get("text").get("name").asString()).isEqualTo("text");
        assertThat(records.get("text").get("label").asString()).isEqualTo("Test text");
        assertThat(records.get("text").get("fields")).extracting(f -> f.get("key").asString())
                .containsExactly("heading", "body", "tone");

        // Described like an entity's field, with every property.
        JsonNode label = field(records.get("test-author-link").get("fields"), "label");
        assertThat(label).isEqualTo(json.readTree("{\"key\":\"label\",\"label\":\"Label\",\"help\":null,"
                + "\"type\":\"text\",\"required\":true,\"listed\":false,\"searchable\":false,"
                + "\"filterable\":false,\"options\":{\"maxLength\":80}}"));
        JsonNode tone = field(records.get("text").get("fields"), "tone");
        assertThat(tone.get("options").get("values")).extracting(JsonNode::asString).contains("CALM");

        JsonNode links = field(records.get("gallery").get("fields"), "links");
        assertThat(links.get("type").asString()).isEqualTo("repeater");
        assertThat(links.get("options"))
                .isEqualTo(json.readTree("{\"records\":[\"test-author-link\"],\"mixed\":false}"));
        assertThat(field(records.get("notice").get("fields"), "linkText").get("label").asString())
                .isEqualTo("Wording of the link"); // from the messages file
        assertThat(field(records.get("notice").get("fields"), "desk").get("options").get("target").asString())
                .isEqualTo("test-plain");
    }

    @Test
    void aTypeWithoutRepeatersHasNoRecords() throws Exception {
        mvc.perform(get("/cms/api/admin/types/test-plain").with(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.records").isMap())
                .andExpect(jsonPath("$.records").isEmpty());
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
    void unknownTypeIs404() throws Exception {
        mvc.perform(get("/cms/api/admin/types/nope").with(admin))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
        mvc.perform(get("/cms/api/admin/types/nope/items").with(admin)).andExpect(status().isNotFound());
    }

    @Test
    void requiresLogin() throws Exception {
        mvc.perform(get("/cms/api/admin/types")).andExpect(status().isUnauthorized());
        mvc.perform(get("/cms/api/admin/types/test-post")).andExpect(status().isUnauthorized());
        mvc.perform(get("/cms/api/admin/types/test-post/items")).andExpect(status().isUnauthorized());
    }
}
