package dev.aquilacms.cms.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;
import org.springframework.web.util.UriUtils;

/**
 * Serves the admin single-page app (built from admin/ into this jar) at /cms/admin.
 *
 * <p><b>WebMvcConfigurer.</b> Spring MVC lets any bean implementing this interface add to the MVC setup (resource
 * handlers, redirects, interceptors...) without replacing Boot's defaults. Several configurers can coexist, so the
 * host's own are untouched. (This is not {@code @EnableWebMvc}, which WOULD switch Boot's MVC defaults off; we never
 * use that.)
 *
 * <p><b>Why our own handlers.</b> Boot normally serves files from META-INF/resources at the URL root, but a host may
 * turn that off ({@code spring.web.resources.add-mappings=false}) or move it ({@code spring.mvc.static-path-pattern}).
 * Registering our own resource handlers for exactly /cms/admin/** makes the screen load whatever the host chose. We
 * only add handlers for our own paths and never touch the host's static resource settings.
 *
 * <p><b>Handler ordering.</b> Spring picks the resource handler whose URL pattern is the most specific match. So
 * /cms/admin/assets/** (hashed build files, cached for a year) wins over the catch-all /cms/admin/** (index.html and
 * deep links, never cached so a new release is seen at once).
 */
@Configuration(proxyBeanMethods = false)
public class AdminPageConfiguration implements WebMvcConfigurer {

    // Where the built admin app sits in the jar, written as a Spring resource location.
    private static final String ADMIN_ROOT = "classpath:/META-INF/resources/cms/admin/";

    /** Registers the two handlers for the app's files: the hashed assets, and everything else under /cms/admin/. */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // Vite puts a content hash in each asset's file name, so a given URL never changes: cache it "forever".
        registry.addResourceHandler("/cms/admin/assets/**")
                .addResourceLocations(ADMIN_ROOT + "assets/")
                .setCacheControl(CacheControl.maxAge(365, TimeUnit.DAYS).cachePublic().immutable());

        // index.html (and the deep-link fallback to it) must be re-checked on every load.
        registry.addResourceHandler("/cms/admin/**")
                .addResourceLocations(ADMIN_ROOT)
                .setCacheControl(CacheControl.noCache())
                // A resolver maps the request path to a file. Ours falls back to index.html for client-side routes.
                // false = no caching resolver: with the fallback every unknown path "exists", so a per-path cache would
                // grow without limit.
                .resourceChain(false)
                .addResolver(new SpaFallbackResolver());
    }

    /**
     * An interceptor runs before the handler for the URL patterns it is registered on, and may answer the request
     * itself, so that the handler is not called. It covers two cases the resource handler cannot:
     * <ul>
     *   <li>The bare /cms/admin/ : Spring's resource handler rejects an empty file path, so the interceptor writes
     *       index.html itself.</li>
     *   <li>A missing file such as /cms/admin/assets/missing.js : the resource handler would throw
     *       NoResourceFoundException, and a host's catch-all {@code @ExceptionHandler(Exception.class)} advice could
     *       turn that into a 500. Answering 404 here keeps the result the same on every host.</li>
     * </ul>
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new AdminRootAndMissingFileInterceptor()).addPathPatterns("/cms/admin/**");
    }

    /** Redirects /cms/admin to /cms/admin/. */
    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        // "/cms/admin" without the slash would not match the handler above, and the app's relative URLs need the slash.
        registry.addRedirectViewController("/cms/admin", "/cms/admin/");
    }

    /** The one rule for "this URL asks for a file, not a Vue route": the last path segment contains a dot. */
    static boolean namesAFile(String path) {
        return path.substring(path.lastIndexOf('/') + 1).contains(".");
    }

    /**
     * A PathResourceResolver (the default "look the file up in the locations" step) that returns index.html when the
     * file does not exist AND the last path segment has no dot. So /cms/admin/entries/5 (a Vue Router route) gets the
     * app, while /cms/admin/missing.js stays a plain 404 instead of an HTML page pretending to be JavaScript.
     */
    static final class SpaFallbackResolver extends PathResourceResolver {
        @Override
        protected Resource getResource(String resourcePath, Resource location) throws IOException {
            Resource found = super.getResource(resourcePath, location);
            if (found != null) {
                return found;
            }
            if (namesAFile(resourcePath)) {
                return null;
            }
            Resource index = location.createRelative("index.html");
            return index.exists() && index.isReadable() ? index : null;
        }
    }

    /** Serves index.html for /cms/admin/, and 404 for a request naming a file (last segment has a dot) not in the jar. */
    static final class AdminRootAndMissingFileInterceptor implements HandlerInterceptor {
        /** Returns false when it has written the response itself, which tells Spring not to call the handler. */
        @Override
        public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
                throws IOException {
            String path = request.getRequestURI().substring(request.getContextPath().length());
            if (!path.startsWith("/cms/admin/")) {
                return true; // the bare /cms/admin redirect
            }
            boolean read = HttpMethod.GET.matches(request.getMethod()) || HttpMethod.HEAD.matches(request.getMethod());
            if (read && path.equals("/cms/admin/")) {
                var index = new ClassPathResource(ADMIN_ROOT.substring("classpath:/".length()) + "index.html");
                response.setContentType("text/html;charset=UTF-8");
                response.setHeader("Cache-Control", CacheControl.noCache().getHeaderValue());
                // HEAD gets the same headers and no body.
                if (HttpMethod.GET.matches(request.getMethod())) {
                    try (var in = index.getInputStream()) {
                        in.transferTo(response.getOutputStream());
                    }
                }
                return false;
            }
            String relative = UriUtils.decode(path.substring("/cms/admin/".length()), StandardCharsets.UTF_8);
            if (namesAFile(relative) && !new ClassPathResource(ADMIN_ROOT.substring("classpath:/".length())
                    + relative).exists()) {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                return false;
            }
            return true;
        }
    }
}
