package dev.aquilacms.cms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.testhost.TestHostApplication;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** The admin single-page app is served from the admin jar at /cms/admin, with deep-link fallback to index.html. */
@SpringBootTest(classes = TestHostApplication.class)
@AutoConfigureMockMvc
class AdminPageIT {

    @Autowired MockMvc mvc;

    @Test
    void rootServesIndex() throws Exception {
        mvc.perform(get("/cms/admin/"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("<div id=\"app\"")))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-cache")));
    }

    @Test
    void deepLinksServeIndex() throws Exception {
        String index = mvc.perform(get("/cms/admin/")).andReturn().getResponse().getContentAsString();
        for (String path : new String[] {"/cms/admin/types/blog-post", "/cms/admin/entries/5"}) {
            String body = mvc.perform(get(path))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                    .andReturn().getResponse().getContentAsString();
            assertThat(body).isEqualTo(index);
        }
    }

    @Test
    void missingAssetIs404() throws Exception {
        mvc.perform(get("/cms/admin/assets/missing.js")).andExpect(status().isNotFound());
    }

    @Test
    void assetsAreCachedLong() throws Exception {
        String index = mvc.perform(get("/cms/admin/")).andReturn().getResponse().getContentAsString();
        Matcher m = Pattern.compile("/cms/admin/(assets/[^\"]+\\.js)").matcher(index);
        assertThat(m.find()).as("index.html names a .js asset").isTrue();
        mvc.perform(get("/cms/admin/" + m.group(1)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("immutable")));
    }

    @Test
    void bareAdminRedirects() throws Exception {
        mvc.perform(get("/cms/admin"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/cms/admin/"));
    }
}
