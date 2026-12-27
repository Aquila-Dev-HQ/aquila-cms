package dev.aquilacms.cms.types;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.testhost.TestHostApplication;
import com.example.testhost.content.TestPriorities;
import dev.aquilacms.cms.support.AdminSession;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

/**
 * A select field whose options come from a bean ({@code @CmsField(options = ...)}), through the admin API. The tables
 * are shared with other ITs, so each test finds its rows through a unique title token.
 */
@SpringBootTest(classes = TestHostApplication.class)
@AutoConfigureMockMvc
class CmsOptionsIT {

    private static final String ITEMS = "/cms/api/admin/types/test-ticket/items";

    @Autowired MockMvc mvc;
    @Autowired TestPriorities priorities;
    RequestPostProcessor admin;

    @BeforeEach
    void login() throws Exception {
        admin = AdminSession.login(mvc);
    }

    @AfterEach
    void restoreOptions() {
        priorities.reset();
    }

    @Test
    void typeDescriptionCarriesTheOptions() throws Exception {
        String field = "$.fields[?(@.key == 'priority')]";
        mvc.perform(get("/cms/api/admin/types/test-ticket").with(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath(field + ".type").value("select"))
                .andExpect(jsonPath(field + ".options.values[0]").value("low"))
                .andExpect(jsonPath(field + ".options.values[1]").value("high"))
                .andExpect(jsonPath(field + ".options.values[2]").isEmpty())
                .andExpect(jsonPath(field + ".options.labels.low").value("Low"))
                .andExpect(jsonPath(field + ".options.labels.high").value("High"));
    }

    @Test
    void unknownValueIsAFieldErrorOnSave() throws Exception {
        create(token(), "urgent")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.priority").value("must be one of: low, high"));
    }

    @Test
    void storedValueReadsBackAsTheString() throws Exception {
        long id = created(token(), "high");

        mvc.perform(get(ITEMS + "/" + id).with(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.priority").value("high"));
    }

    @Test
    void storedValueNoLongerAnOptionFailsPublish() throws Exception {
        long id = created(token(), "high");
        priorities.onlyLow();

        mvc.perform(post(ITEMS + "/" + id + "/publish").with(admin))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.priority").value("must be one of: low"));
        mvc.perform(get(ITEMS + "/" + id).with(admin))
                .andExpect(jsonPath("$.publication.status").value("DRAFT"));
    }

    /** Otherwise a removed option would keep its items on the public site. */
    @Test
    void storedValueNoLongerAnOptionCanStillBeUnpublished() throws Exception {
        long id = created(token(), "high");
        mvc.perform(post(ITEMS + "/" + id + "/publish").with(admin)).andExpect(status().isOk());
        priorities.onlyLow();

        mvc.perform(post(ITEMS + "/" + id + "/unpublish").with(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publication.status").value("DRAFT"))
                .andExpect(jsonPath("$.data.priority").value("high"));
    }

    /** Unpublish applies the waiting edit first, and that edit may hold the removed option too. */
    @Test
    void pendingEditWithARemovedOptionDoesNotBlockUnpublish() throws Exception {
        long id = created("Before " + token(), "high");
        mvc.perform(post(ITEMS + "/" + id + "/publish").with(admin)).andExpect(status().isOk());
        mvc.perform(put(ITEMS + "/" + id).with(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"data\":{\"title\":\"After\",\"priority\":\"high\"}}"))
                .andExpect(status().isOk());
        priorities.onlyLow();

        mvc.perform(post(ITEMS + "/" + id + "/publish").with(admin))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.priority").value("must be one of: low"));
        mvc.perform(post(ITEMS + "/" + id + "/unpublish").with(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.publication.status").value("DRAFT"))
                .andExpect(jsonPath("$.data.title").value("After"))
                .andExpect(jsonPath("$.data.priority").value("high"));
    }

    @Test
    void filterableOptionsFieldFilters() throws Exception {
        String t = token();
        long high = created("High " + t, "high");
        created("Low " + t, "low");

        mvc.perform(get(ITEMS).param("q", t).param("priority", "high").with(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value(high));
    }

    private static String token() {
        // Letters only, and still unique: each hex digit becomes its own letter (0-9 -> g-p). Turning every digit into
        // the same "x" made two tokens equal now and then, and these ITs share one database.
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12).chars()
                .map(c -> Character.isDigit(c) ? 'g' + (c - '0') : c)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
    }

    private ResultActions create(String title, String priority) throws Exception {
        return mvc.perform(post(ITEMS).with(admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"data\":{\"title\":\"" + title + "\",\"priority\":\"" + priority + "\"}}"));
    }

    private long created(String title, String priority) throws Exception {
        String body = create(title, priority).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = JsonMapper.builder().build().readTree(body).get("id").asLong();
        assertThat(id).isPositive();
        return id;
    }
}
