package dev.aquilacms.cms.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.testhost.TestHostApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/**
 * With aquila.cms.enabled=false the module's configuration (including AdminPageConfiguration) is not loaded, so only
 * Boot's default static mapping serves the admin jar: the exact file /cms/admin/index.html, nothing else.
 */
@SpringBootTest(classes = TestHostApplication.class, properties = {
        "aquila.cms.enabled=false",
        // A plain host without Spring Security, so the answers below are Boot's static mapping alone. Also without JPA:
        // the test host's content entities reference the CMS's MediaAsset, which only the CMS registers for scanning,
        // so with the CMS off Hibernate could not start (and this test needs no database). aquila-core's registry needs
        // Hibernate, so it goes too.
        "spring.autoconfigure.exclude="
                + "dev.aquilacms.core.config.AquilaCoreAutoConfiguration,"
                + "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration,"
                + "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration,"
                + "org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration,"
                + "org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterAutoConfiguration"})
@AutoConfigureMockMvc
class AdminPageCmsDisabledIT {

    @Autowired MockMvc mvc;

    @Test
    void onlyTheExactIndexFileIsServed() throws Exception {
        mvc.perform(get("/cms/admin/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("<div id=\"app\"")));
        // The directory URL does not give the page (Boot answers an empty 200 here, not index.html).
        mvc.perform(get("/cms/admin/"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("<div id=\"app\""))));
        // A deep link is not a file: Boot raises NoResourceFoundException (404 on a plain host; this test host's catch-all
        // @ExceptionHandler(Exception.class) turns it into a 500, which is what the module's interceptor protects against).
        mvc.perform(get("/cms/admin/entries/5")).andExpect(status().isInternalServerError());
    }
}
