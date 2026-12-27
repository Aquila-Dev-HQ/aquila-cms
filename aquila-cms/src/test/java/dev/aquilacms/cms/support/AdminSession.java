package dev.aquilacms.cms.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import jakarta.servlet.http.Cookie;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Test helper: logs in as the admin once and hands back a RequestPostProcessor (a hook that edits a MockMvc request
 * before it is sent) that adds the session, the CSRF cookie and the CSRF header. Reused by later admin ITs.
 */
public final class AdminSession {

    private AdminSession() {}

    public static RequestPostProcessor login(MockMvc mvc) throws Exception {
        // 1. any public admin call hands out the CSRF cookie
        Cookie csrf = mvc.perform(get("/cms/api/admin/config")).andReturn().getResponse().getCookie("CMS-XSRF-TOKEN");
        // 2. logging in rotates the token, so the cookie from the login response is the one to keep
        MvcResult r = mvc.perform(post("/cms/api/admin/login")
                        .cookie(csrf).header("X-CMS-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"secret\"}"))
                .andReturn();
        assertThat(r.getResponse().getStatus()).as("admin login").isEqualTo(200);
        Cookie rotated = r.getResponse().getCookie("CMS-XSRF-TOKEN");
        MockHttpSession session = (MockHttpSession) r.getRequest().getSession(false);
        return request -> {
            request.setSession(session);
            request.setCookies(rotated);
            request.addHeader("X-CMS-XSRF-TOKEN", rotated.getValue());
            return request;
        };
    }
}
