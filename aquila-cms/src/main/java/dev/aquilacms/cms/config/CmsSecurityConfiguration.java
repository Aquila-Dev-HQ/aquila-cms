package dev.aquilacms.cms.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.CsrfConfigurer;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.util.StringUtils;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Security for the CMS, and only for the CMS.
 *
 * <p><b>How Spring Security is organised.</b> Every request passes through a {@link SecurityFilterChain}: an ordered
 * list of servlet filters (session lookup, CSRF check, authorisation, ...). An app may define several chains. Each one
 * has a {@code securityMatcher} saying which URLs it handles, and Spring uses the FIRST chain (by {@code @Order}, low
 * number first) whose matcher fits. Ours matches only {@code /cms/**} and sits near the front, so nothing outside
 * /cms ever reaches it.
 *
 * <p><b>Why the host's own pages stay open.</b> Boot's default security (everything needs a generated-password login)
 * is itself a SecurityFilterChain bean that is only created when NO other SecurityFilterChain bean exists. By
 * registering ours (and ordering this auto-configuration before Boot's), that default backs off. A host with no
 * security setup therefore keeps its non-/cms URLs open: the module neither authenticates nor CSRF-checks them. A host
 * with its own chain keeps working too: ours only claims /cms/**.
 *
 * <p><b>What does still apply to host URLs.</b> Any SecurityFilterChain bean makes Spring Security's request firewall
 * (StrictHttpFirewall) inspect EVERY request, including the host's: it rejects path parameters such as
 * {@code ;jsessionid=...}, encoded slashes and unusual HTTP methods with a 400. That is standard Spring Security
 * hardening and cannot be scoped to /cms.
 *
 * <p><b>The generated-password log line.</b> Boot's UserDetailsServiceAutoConfiguration creates a default user with a
 * random password (and logs it) whenever spring-security is on the classpath and the app has no UserDetailsService
 * bean. We deliberately provide none, so in a host without its own security that line still appears. It is Boot's
 * standard behaviour; the module never uses that user (see {@link CmsAuthenticator}).
 *
 * <p><b>Why there are no global security beans here.</b> We never publish an AuthenticationManager,
 * UserDetailsService, PasswordEncoder or CorsConfigurationSource bean: such beans are picked up by the whole
 * application and would silently change the host's login, password handling or CORS. Everything is built privately
 * inside the methods below; {@link CmsAuthenticator} is the single small bean that carries the result.
 */
// proxyBeanMethods = false: skip the CGLIB proxy Spring normally makes so @Bean methods can call each other. Ours never
// do, so this is faster and simpler. @EnableWebSecurity switches on Spring Security's web support (it provides the
// HttpSecurity builder); Boot does this too, and repeating it is harmless, but it keeps us working if a host excludes
// Boot's security auto-configuration.
@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
public class CmsSecurityConfiguration {

    /** Session attribute holding the CMS login (kept separate from the host's, see newContextRepository). */
    public static final String CONTEXT_KEY = "AQUILA_CMS_SECURITY_CONTEXT";
    // The cookie that holds the CSRF token, the request header the admin app sends it back in, and the cookie's path.
    static final String CSRF_COOKIE = "CMS-XSRF-TOKEN";
    static final String CSRF_HEADER = "X-CMS-XSRF-TOKEN";
    static final String CSRF_PATH = "/cms";

    /**
     * Builds the private login machinery: look the admin up in memory, compare with the configured bcrypt hash.
     * The delegating encoder reads the {bcrypt} prefix of the stored hash to choose the algorithm.
     */
    @Bean
    CmsAuthenticator aquilaCmsAuthenticator(AquilaCmsProperties properties) {
        var users = new InMemoryUserDetailsManager(User.withUsername(properties.admin().username())
                .password(properties.admin().passwordHash())
                .roles("CMS_ADMIN")
                .build());
        var provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(PasswordEncoderFactories.createDelegatingPasswordEncoder());
        return new CmsAuthenticator(new ProviderManager(provider));
    }

    /**
     * The filter chain for /cms/**. Open to everyone: GET on the public API and the media files, the admin app's own
     * files, and the admin API's config and login routes. Every other request needs the CMS login, and every unsafe
     * one (POST, PUT, DELETE) the CSRF token as well.
     *
     * <p>{@code @Order(HIGHEST_PRECEDENCE + 10)} puts this chain ahead of any chain the host defines (hosts normally
     * use the default order, which is last), so /cms/** is always handled here.
     */
    @Bean(name = "aquilaCmsSecurityFilterChain")
    @Order(Ordered.HIGHEST_PRECEDENCE + 10)
    SecurityFilterChain aquilaCmsSecurityFilterChain(HttpSecurity http, AquilaCmsProperties properties)
            throws Exception {
        http.securityMatcher("/cms/**");

        http.authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.GET, "/cms/api/content/**", "/cms/api/types/**", "/cms/media/**")
                .permitAll()
                .requestMatchers("/cms/admin/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/cms/api/admin/config").permitAll()
                .requestMatchers(HttpMethod.POST, "/cms/api/admin/login").permitAll()
                .anyRequest().authenticated());

        // The SPA (using fetch) gets JSON problem bodies: 401 when not logged in (never a redirect to an HTML login
        // page) and 403 when logged in but refused, e.g. a missing CSRF token.
        AuthenticationEntryPoint unauthorized = (req, res, ex) ->
                writeProblem(res, HttpStatus.UNAUTHORIZED, "Authentication required");
        AccessDeniedHandler forbidden = (req, res, ex) -> writeProblem(res, HttpStatus.FORBIDDEN,
                "Access denied (missing or invalid CSRF token, or not permitted)");
        http.exceptionHandling(e -> e.authenticationEntryPoint(unauthorized).accessDeniedHandler(forbidden));

        // Keep the login in the HTTP session (JSESSIONID cookie) and turn off everything form/basic-auth related:
        // login is a JSON endpoint handled by AuthController, which saves the context into this same repository.
        http.securityContext(c -> c.securityContextRepository(newContextRepository()));
        // No request cache: by default a denied anonymous request is saved in a NEW HTTP session so a form login could
        // replay it. We have no form login, so skip it (otherwise every anonymous probe of /cms/api/admin/** would
        // create a session and hand out a JSESSIONID cookie).
        http.requestCache(c -> c.disable());
        http.formLogin(f -> f.disable()).httpBasic(b -> b.disable()).logout(l -> l.disable());

        configureCsrf(http);

        // CORS only when the host asked for cross-origin reads. The source is a plain local object handed to the
        // filter, deliberately not a bean (a CorsConfigurationSource bean would apply to the host's URLs too).
        List<String> origins = properties.cors().allowedOrigins();
        if (origins != null && !origins.isEmpty()) {
            var cors = new CorsConfiguration();
            cors.setAllowedOrigins(origins);
            cors.setAllowedMethods(List.of("GET"));
            var source = new UrlBasedCorsConfigurationSource();
            source.registerCorsConfiguration("/cms/api/content/**", cors);
            source.registerCorsConfiguration("/cms/api/types/**", cors);
            source.registerCorsConfiguration("/cms/media/**", cors);
            http.cors(c -> c.configurationSource(source));
        }

        return http.build();
    }

    /** Writes an RFC 9457 problem body by hand: these handlers run in the filter chain, before Spring MVC. */
    private static void writeProblem(HttpServletResponse res, HttpStatus status, String detail) throws IOException {
        res.setStatus(status.value());
        res.setContentType("application/problem+json");
        res.setCharacterEncoding("UTF-8");
        res.getWriter().write("{\"type\":\"about:blank\",\"title\":\"" + status.getReasonPhrase()
                + "\",\"status\":" + status.value() + ",\"detail\":\"" + detail + "\"}");
    }

    /**
     * Stores the CMS login in the HTTP session under its OWN attribute name. With the default name the host's chain
     * would read the same attribute, so a CMS admin login would count as a login on the host's pages (and a host
     * login would open the CMS). A separate key keeps the two logins independent.
     */
    public static HttpSessionSecurityContextRepository newContextRepository() {
        var repository = new HttpSessionSecurityContextRepository();
        repository.setSpringSecurityContextKey(CONTEXT_KEY);
        return repository;
    }

    /**
     * The CSRF cookie repository. Static so AuthController can build an identical one to rotate the token (the
     * repository keeps no state: the token lives only in the cookie).
     */
    public static CookieCsrfTokenRepository newCsrfRepository() {
        var repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookieName(CSRF_COOKIE);
        repository.setHeaderName(CSRF_HEADER);
        repository.setCookiePath(CSRF_PATH);
        return repository;
    }

    /**
     * CSRF for a single-page app (Spring Security reference, "Single-Page Applications"). The flow:
     * <ol>
     *   <li>The server writes the token into a cookie the JavaScript CAN read (httpOnly=false).</li>
     *   <li>The SPA copies the cookie value into the X-CMS-XSRF-TOKEN header on every unsafe request (POST/PUT/...).</li>
     *   <li>The server compares header to token; a different site cannot read our cookie, so it cannot forge it.</li>
     * </ol>
     * The token is created lazily, so {@link CsrfCookieFilter} touches it on every request to force the cookie out
     * (otherwise nothing would ever set it for a SPA that never renders a form). It runs only for the admin URLs, so
     * public reads never get a Set-Cookie header (keeps them cacheable).
     */
    private static void configureCsrf(HttpSecurity http) throws Exception {
        var repository = newCsrfRepository();

        // csrf.spa() would be shorter but cannot set our cookie/header names, so it is configured by hand.
        http.csrf((CsrfConfigurer<HttpSecurity> csrf) -> csrf
                .csrfTokenRepository(repository)
                .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler()));
        http.addFilterAfter(new CsrfCookieFilter(), BasicAuthenticationFilter.class);
    }

    /**
     * Accepts the RAW token from the header (what the SPA sends from the cookie). Spring's default handler expects a
     * masked (XOR-encoded) token, which the SPA cannot produce; masking only helps when tokens are rendered into
     * HTML, which a JSON API never does, so the raw value is safe here. Mirrors the reference's SpaCsrfTokenRequestHandler.
     */
    private static final class SpaCsrfTokenRequestHandler implements CsrfTokenRequestHandler {
        private final CsrfTokenRequestHandler plain = new CsrfTokenRequestAttributeHandler();
        private final CsrfTokenRequestHandler xor = new XorCsrfTokenRequestAttributeHandler();

        /** Makes the token available to the request the way Spring's default (masking) handler does. */
        @Override
        public void handle(HttpServletRequest request, HttpServletResponse response, Supplier<CsrfToken> csrfToken) {
            xor.handle(request, response, csrfToken);
        }

        /** A header value is the raw token; without the header, a masked token in a request parameter is accepted. */
        @Override
        public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken csrfToken) {
            String header = request.getHeader(csrfToken.getHeaderName());
            return StringUtils.hasText(header)
                    ? plain.resolveCsrfTokenValue(request, csrfToken)
                    : xor.resolveCsrfTokenValue(request, csrfToken);
        }
    }

    /** Reads the deferred token once per request, which makes the repository write the CSRF cookie to the response. */
    private static final class CsrfCookieFilter extends OncePerRequestFilter {
        /** Skips everything except the admin app and the admin API. */
        @Override
        protected boolean shouldNotFilter(HttpServletRequest request) {
            String path = request.getRequestURI();
            return !(path.startsWith("/cms/admin/") || path.equals("/cms/admin") || path.startsWith("/cms/api/admin/"));
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            CsrfToken token = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
            if (token != null) {
                token.getToken();
            }
            chain.doFilter(request, response);
        }
    }
}
