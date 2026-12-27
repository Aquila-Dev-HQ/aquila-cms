package dev.aquilacms.cms.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.testhost.TestHostApplication;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(classes = TestHostApplication.class)
@AutoConfigureMockMvc
class SecurityIT {

    static final String COOKIE = "CMS-XSRF-TOKEN";
    static final String HEADER = "X-CMS-XSRF-TOKEN";

    @Autowired MockMvc mvc;

    private Cookie csrfCookie() throws Exception {
        MvcResult r = mvc.perform(get("/cms/api/admin/config")).andReturn();
        return r.getResponse().getCookie(COOKIE);
    }

    private MockHttpSession login(Cookie csrf, String password) throws Exception {
        MvcResult r = mvc.perform(post("/cms/api/admin/login")
                        .cookie(csrf).header(HEADER, csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"" + password + "\"}"))
                .andReturn();
        assertThat(r.getResponse().getStatus()).as("login status for helper").isEqualTo(200);
        HttpSession s = r.getRequest().getSession(false);
        assertThat(s).as("session after login").isNotNull();
        return (MockHttpSession) s;
    }

    @Test
    void hostSessionLoginDoesNotOpenCms() throws Exception {
        // A user logged in through the host's own chain keeps its context under Spring's DEFAULT session key.
        var session = new MockHttpSession();
        session.setAttribute(
                org.springframework.security.web.context.HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
                new org.springframework.security.core.context.SecurityContextImpl(
                        org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(
                                "admin", null, java.util.List.of(
                                        new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")))));
        mvc.perform(get("/cms/api/admin/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void adminApiRequiresLogin() throws Exception {
        mvc.perform(get("/cms/api/admin/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void anonymousAdminRequestCreatesNoSession() throws Exception {
        // Without "requestCache disabled" Spring Security saves the denied request in a new HTTP session (and the
        // browser would receive a JSESSIONID cookie from every anonymous probe of /cms/api/admin/**).
        MvcResult r = mvc.perform(get("/cms/api/admin/me")).andExpect(status().isUnauthorized()).andReturn();
        assertThat(r.getRequest().getSession(false)).isNull();
        assertThat(r.getResponse().getHeaders("Set-Cookie")).noneMatch(c -> c.contains("JSESSIONID"));
    }

    @Test
    void logoutLeavesTheRestOfTheHttpSessionAlone() throws Exception {
        MockHttpSession session = login(csrfCookie(), "secret");
        session.setAttribute("hostCart", "3 items"); // something the HOST keeps in the same session
        Cookie csrf = csrfCookie();
        mvc.perform(post("/cms/api/admin/logout").session(session).cookie(csrf).header(HEADER, csrf.getValue()))
                .andExpect(status().isNoContent());
        assertThat(session.isInvalid()).as("session must not be invalidated").isFalse();
        assertThat(session.getAttribute("hostCart")).isEqualTo("3 items");
        assertThat(session.getAttribute("AQUILA_CMS_SECURITY_CONTEXT")).isNull();
        mvc.perform(get("/cms/api/admin/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void configIsPublic() throws Exception {
        mvc.perform(get("/cms/api/admin/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.siteName").value("CMS"))
                .andExpect(cookie().exists(COOKIE))
                .andExpect(cookie().path(COOKIE, "/cms"))
                .andExpect(cookie().httpOnly(COOKIE, false));
    }

    @Test
    void loginFlow() throws Exception {
        Cookie csrf = csrfCookie();
        MockHttpSession before = new MockHttpSession();
        String oldId = before.getId();
        MvcResult r = mvc.perform(post("/cms/api/admin/login")
                        .session(before)
                        .cookie(csrf).header(HEADER, csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"secret\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("admin"))
                .andReturn();
        MockHttpSession session = (MockHttpSession) r.getRequest().getSession(false);
        assertThat(session.getId()).isNotEqualTo(oldId);

        mvc.perform(get("/cms/api/admin/me").session(session))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"username\":\"admin\"}"));
    }

    @Test
    void wrongPasswordIs401() throws Exception {
        Cookie csrf = csrfCookie();
        mvc.perform(post("/cms/api/admin/login")
                        .cookie(csrf).header(HEADER, csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"nope\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void loginWithoutCsrfIs403() throws Exception {
        mvc.perform(post("/cms/api/admin/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"secret\"}"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.title").value("Forbidden"));
    }

    @Test
    void malformedLoginBodyIs400Problem() throws Exception {
        Cookie csrf = csrfCookie();
        for (String body : new String[] {"{not json", ""}) {
            mvc.perform(post("/cms/api/admin/login").cookie(csrf).header(HEADER, csrf.getValue())
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                    .andExpect(jsonPath("$.status").value(400));
        }
    }

    @Test
    void publicMediaReadsDoNotSetCsrfCookie() throws Exception {
        assertThat(mvc.perform(get("/cms/media/x")).andReturn().getResponse().getCookie(COOKIE)).isNull();
        assertThat(csrfCookie()).isNotNull();
    }

    @Test
    void publicContentReadsDoNotSetCsrfCookie() throws Exception {
        MvcResult r = mvc.perform(get("/cms/api/content/anything")).andReturn();
        assertThat(r.getResponse().getCookie(COOKIE)).isNull();
        MvcResult types = mvc.perform(get("/cms/api/types/anything")).andReturn();
        assertThat(types.getResponse().getCookie(COOKIE)).isNull();
    }

    @Test
    void csrfTokenRotatesOnLoginAndLogout() throws Exception {
        Cookie before = csrfCookie();
        MvcResult login = mvc.perform(post("/cms/api/admin/login")
                        .cookie(before).header(HEADER, before.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"secret\"}"))
                .andExpect(status().isOk()).andReturn();
        Cookie afterLogin = login.getResponse().getCookie(COOKIE);
        assertThat(afterLogin).isNotNull();
        assertThat(afterLogin.getValue()).isNotEqualTo(before.getValue());

        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
        MvcResult logout = mvc.perform(post("/cms/api/admin/logout").session(session)
                        .cookie(afterLogin).header(HEADER, afterLogin.getValue()))
                .andExpect(status().isNoContent()).andReturn();
        Cookie afterLogout = logout.getResponse().getCookie(COOKIE);
        assertThat(afterLogout).isNotNull();
        assertThat(afterLogout.getValue()).isNotEqualTo(afterLogin.getValue());
    }

    @Test
    void firewallAppliesToHostUrls() throws Exception {
        // Documented behaviour: once any SecurityFilterChain exists, Spring Security's request firewall inspects EVERY
        // request, including the host's. It rejects path parameters (";"), encoded slashes, odd HTTP methods.
        // The module does not authenticate or CSRF-check host URLs, but this hardening is not avoidable.
        mvc.perform(get("/host/hello;jsessionid=abc")).andExpect(status().isBadRequest());
    }

    @Test
    void postWithoutCsrfIs403() throws Exception {
        MockHttpSession session = login(csrfCookie(), "secret");
        mvc.perform(post("/cms/api/admin/logout").session(session))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
        // with the token it works (204) and the session no longer authenticates
        Cookie csrf = csrfCookie();
        mvc.perform(post("/cms/api/admin/logout").session(session).cookie(csrf).header(HEADER, csrf.getValue()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/cms/api/admin/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void hostPagesUntouched() throws Exception {
        mvc.perform(get("/host/hello"))
                .andExpect(status().isOk())
                .andExpect(content().string("hello"))
                .andExpect(header().doesNotExist("WWW-Authenticate"));
        mvc.perform(post("/host/echo").contentType(MediaType.TEXT_PLAIN).content("ping"))
                .andExpect(status().isOk())
                .andExpect(content().string("ping"))
                .andExpect(header().doesNotExist("WWW-Authenticate"));
    }
}
