package dev.aquilacms.cms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.testhost.TestHostApplication;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/**
 * A host that turned off Boot's static resources or moved them must not break the admin screen,
 * because the module registers its own handlers. Its own class because these properties need their own Spring context.
 */
@SpringBootTest(classes = TestHostApplication.class, properties = {
        "spring.web.resources.add-mappings=false",
        "spring.mvc.static-path-pattern=/static/**"})
@AutoConfigureMockMvc
class AdminPageHostSettingsIT {

    @Autowired MockMvc mvc;

    @Test
    void worksWithHostStaticMappingsOff() throws Exception {
        mvc.perform(get("/cms/admin/"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("<div id=\"app\"")));
        mvc.perform(get("/cms/admin/types/blog-post"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("<div id=\"app\"")));
    }

    @Test
    void servesHashedAssetsAndNotMissingOnesWithHostStaticMappingsOff() throws Exception {
        String index = mvc.perform(get("/cms/admin/")).andReturn().getResponse().getContentAsString();
        Matcher m = Pattern.compile("(?:src|href)=\"(/cms/admin/assets/[^\"]+\\.js)\"").matcher(index);
        assertThat(m.find()).as("a hashed .js asset in index.html").isTrue();
        mvc.perform(get(m.group(1)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("immutable")));
        mvc.perform(get("/cms/admin/assets/missing.js")).andExpect(status().isNotFound());
    }
}
