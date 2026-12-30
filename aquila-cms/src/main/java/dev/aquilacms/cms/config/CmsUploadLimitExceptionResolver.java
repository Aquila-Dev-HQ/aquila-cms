package dev.aquilacms.cms.config;

import dev.aquilacms.cms.service.PayloadTooLargeException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.springframework.core.Ordered;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

/**
 * Turns "the multipart parser refused this upload" into a 413 problem response for /cms/** requests only.
 *
 * <p>Why a {@code HandlerExceptionResolver} and not the {@code @RestControllerAdvice}: Spring parses a multipart body
 * before it picks a controller, so when the host's {@code spring.servlet.multipart.*} limit is hit there is no handler
 * yet, and a controller advice scoped to our controller package never sees the exception. Resolvers are consulted for
 * every exception DispatcherServlet catches, handler or not. Highest precedence makes it run before Spring's default
 * resolver, which would otherwise answer with an empty 413. It returns null for anything that is not ours, which tells
 * Spring "not handled, try the next resolver", so the host's own paths behave exactly as before.
 */
public class CmsUploadLimitExceptionResolver implements HandlerExceptionResolver, Ordered {

    private final AquilaCmsProperties props;

    public CmsUploadLimitExceptionResolver(AquilaCmsProperties props) {
        this.props = props;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    /**
     * Writes the 413 problem body itself and returns an empty {@code ModelAndView}, which means "handled". Returns
     * null for any other exception, and for a path outside /cms/.
     */
    @Override
    public ModelAndView resolveException(HttpServletRequest request, HttpServletResponse response, Object handler,
            Exception ex) {
        if (!(ex instanceof MaxUploadSizeExceededException tooLarge) || !isCmsPath(request)) {
            return null;
        }
        // The exception does not always know the limit that was hit; the CMS's own limit is then the figure to show.
        long limit = tooLarge.getMaxUploadSize() > 0 ? tooLarge.getMaxUploadSize()
                : props.media().maxUploadSize().toBytes();
        response.setStatus(413);
        response.setContentType("application/problem+json");
        response.setCharacterEncoding("UTF-8");
        String body = "{\"type\":\"about:blank\",\"title\":\"Content Too Large\",\"status\":413,\"detail\":\"File exceeds "
                + "the upload limit of " + PayloadTooLargeException.describe(limit) + "\",\"instance\":\""
                + jsonEscape(request.getRequestURI()) + "\"}";
        try {
            response.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return new ModelAndView(); // empty view: the response is already complete
    }

    /** Escapes backslashes and double quotes, so that the request URI can sit inside a JSON string. */
    private static String jsonEscape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /** Whether the request's path, with the context path taken off, is below /cms/. */
    private static boolean isCmsPath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String ctx = request.getContextPath();
        String path = ctx != null && !ctx.isEmpty() && uri.startsWith(ctx) ? uri.substring(ctx.length()) : uri;
        return path.startsWith("/cms/");
    }
}
