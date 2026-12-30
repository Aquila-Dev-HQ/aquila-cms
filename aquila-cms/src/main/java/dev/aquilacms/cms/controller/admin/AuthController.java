package dev.aquilacms.cms.controller.admin;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.aquilacms.cms.admin.AdminPlugins;
import dev.aquilacms.cms.config.AquilaCmsProperties;
import dev.aquilacms.cms.config.CmsAuthenticator;
import dev.aquilacms.cms.config.CmsSecurityConfiguration;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.security.Principal;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Login, logout and "who am I" for the admin SPA. All under /cms/api/admin (see CmsSecurityConfiguration). */
@RestController
@RequestMapping("/cms/api/admin")
public class AuthController {

    /** The JSON body of a login. */
    public record LoginRequest(@JsonProperty("username") String username, @JsonProperty("password") String password) {}

    private final CmsAuthenticator authenticator;
    private final AquilaCmsProperties properties;
    private final AdminPlugins plugins;
    // The same session-backed store the security filter chain reads from.
    private final HttpSessionSecurityContextRepository contexts = CmsSecurityConfiguration.newContextRepository();

    // Same configuration as the chain's CSRF repository; used only to issue a fresh token (it holds no state).
    private final CookieCsrfTokenRepository csrf = CmsSecurityConfiguration.newCsrfRepository();

    public AuthController(CmsAuthenticator authenticator, AquilaCmsProperties properties, AdminPlugins plugins) {
        this.authenticator = authenticator;
        this.properties = properties;
        this.plugins = plugins;
    }

    /** GET /config: the site's name and the URLs of the modules' admin bundles. Needs no login. */
    @GetMapping("/config")
    public Map<String, Object> config() {
        // Public, and asked for once when the admin app starts: before login it already knows which bundles to load.
        return Map.of("siteName", properties.siteName(), "plugins", plugins.urls());
    }

    /**
     * POST /login: checks the username and password and keeps the login in the HTTP session. Answers the username,
     * or a 401 problem when they are wrong. Needs no login, but like every POST it needs the CSRF token.
     */
    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest body, HttpServletRequest request,
            HttpServletResponse response) {
        Authentication auth;
        try {
            auth = authenticator.authenticate(
                    body.username() == null ? "" : body.username(), body.password() == null ? "" : body.password());
        } catch (AuthenticationException e) {
            ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Invalid username or password");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(p);
        }
        // Session fixation protection: if a session already exists, give it a fresh id so an id planted before login
        // is worthless afterwards; otherwise start one.
        if (request.getSession(false) != null) {
            request.changeSessionId();
        } else {
            request.getSession(true);
        }
        // Since Spring Security 6 a manual login is NOT saved automatically: put it in the context and store it.
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
        rotateCsrfToken(request, response);
        return ResponseEntity.ok(Map.of("username", auth.getName()));
    }

    /** POST /logout: forgets the CMS login and keeps the rest of the HTTP session. Answers 204. */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        // Do NOT invalidate the whole HTTP session: the host may keep its own data (cart, its own login) in it, and
        // logging out of the CMS must not log the visitor out of the host. Remove only our own attribute.
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.removeAttribute(CmsSecurityConfiguration.CONTEXT_KEY);
            request.changeSessionId(); // fresh id after a privilege change, same as on login
        }
        SecurityContextHolder.clearContext();
        rotateCsrfToken(request, response);
        return ResponseEntity.noContent().build();
    }

    /** A new CSRF token on every privilege change (like Spring's CsrfAuthenticationStrategy): the new cookie is sent now. */
    private void rotateCsrfToken(HttpServletRequest request, HttpServletResponse response) {
        csrf.saveToken(csrf.generateToken(request), request, response);
    }

    /** GET /me: the username of the login. An anonymous request never gets here: the filter chain answers it 401. */
    @GetMapping("/me")
    public Map<String, String> me(Principal principal) {
        return Map.of("username", principal.getName());
    }
}
