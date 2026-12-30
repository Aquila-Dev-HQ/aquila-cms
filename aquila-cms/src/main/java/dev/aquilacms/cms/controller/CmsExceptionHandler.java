package dev.aquilacms.cms.controller;

import dev.aquilacms.cms.service.CmsConflictException;
import dev.aquilacms.cms.service.CmsNotFoundException;
import dev.aquilacms.cms.service.CmsValidationException;
import dev.aquilacms.cms.service.PayloadTooLargeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns exceptions into RFC 9457 problem responses. It is an "advice" bean: when a controller throws, Spring MVC looks
 * in these beans for an {@code @ExceptionHandler} method that takes the exception, and sends what it returns.
 * {@code basePackages} limits this advice to controllers in dev.aquilacms.cms.controller: a global advice would also
 * rewrite the host site's own error responses.
 *
 * <p>{@code @Order(HIGHEST_PRECEDENCE)}: advice beans are consulted in order and the first one that has a matching
 * handler wins. A host with a catch-all {@code @ExceptionHandler(Exception.class)} advice (default, i.e. last, order)
 * would otherwise be asked first or tie with us and could swallow CMS errors. Going first is safe because this advice
 * only ever applies to the CMS controllers (see {@code basePackages}), never to the host's.
 *
 * <p>Extending {@link ResponseEntityExceptionHandler} makes Spring's standard MVC exceptions (type mismatch, missing
 * parameter, unsupported media type, ...) come out as RFC 9457 problem bodies too, instead of Boot's
 * {@code {timestamp, status, error, path}} JSON. 405/415 raised before any handler is chosen (no controller matched
 * the URL) never reach this advice and keep Boot's default shape.
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackages = "dev.aquilacms.cms.controller")
public class CmsExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(CmsExceptionHandler.class);

    /** 400, with the messages keyed by field name in an extra {@code errors} property of the problem body. */
    @ExceptionHandler(CmsValidationException.class)
    ProblemDetail validation(CmsValidationException e) {
        ProblemDetail p = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Validation failed");
        p.setTitle("Validation failed");
        p.setProperty("errors", e.getErrors());
        return p;
    }

    /** Malformed or missing JSON request body. */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException e,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return handleExceptionInternal(e,
                ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Malformed or missing request body"),
                headers, status, request);
    }

    /** 404 with the exception's message. */
    @ExceptionHandler(CmsNotFoundException.class)
    ProblemDetail notFound(CmsNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    /** 409 with the exception's message, which says why the action is refused. */
    @ExceptionHandler(CmsConflictException.class)
    ProblemDetail conflict(CmsConflictException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    /** A database constraint (e.g. unique slug) rejected a write that slipped past our own checks. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail integrity(DataIntegrityViolationException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "conflicting change");
    }

    /** The module's own size check in MediaService. */
    @ExceptionHandler(PayloadTooLargeException.class)
    ProblemDetail tooLarge(PayloadTooLargeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONTENT_TOO_LARGE, e.getMessage());
    }

    /**
     * Only reached when multipart parsing is lazy (resolved inside a controller). Normally parsing fails before any
     * handler exists and CmsUploadLimitExceptionResolver answers instead; this stays as a safety net.
     */
    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(MaxUploadSizeExceededException e,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        long max = e.getMaxUploadSize();
        String limit = max > 0 ? PayloadTooLargeException.describe(max) : "the configured maximum";
        return handleExceptionInternal(e, ProblemDetail.forStatusAndDetail(HttpStatus.CONTENT_TOO_LARGE,
                "File exceeds the upload limit of " + limit), headers, status, request);
    }

    /**
     * Last resort for anything unexpected inside a CMS controller. The client gets a generic message (an exception's
     * own text can name tables, paths or values); the real cause goes to the log.
     */
    @ExceptionHandler(Exception.class)
    ProblemDetail unexpected(Exception e) {
        log.error("Unexpected error in an Aquila CMS controller", e);
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error");
    }
}
