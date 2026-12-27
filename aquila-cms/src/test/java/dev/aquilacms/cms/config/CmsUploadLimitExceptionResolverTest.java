package dev.aquilacms.cms.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

class CmsUploadLimitExceptionResolverTest {

    private final CmsUploadLimitExceptionResolver resolver = new CmsUploadLimitExceptionResolver(
            new AquilaCmsProperties(true, "CMS", null, new AquilaCmsProperties.Media(null, DataSize.ofMegabytes(10)),
                    null, null));

    @Test
    void ignoresHostPaths() {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/host/echo");
        MockHttpServletResponse res = new MockHttpServletResponse();
        assertThat(resolver.resolveException(req, res, null, new MaxUploadSizeExceededException(1024))).isNull();
        assertThat(res.getStatus()).isEqualTo(200);
        // a path that merely starts with "/cms" but is not under /cms/ is also the host's
        req = new MockHttpServletRequest("POST", "/cmsx/upload");
        assertThat(resolver.resolveException(req, res, null, new MaxUploadSizeExceededException(1024))).isNull();
    }

    @Test
    void ignoresOtherExceptions() {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/cms/api/admin/media");
        assertThat(resolver.resolveException(req, new MockHttpServletResponse(), null, new RuntimeException("x")))
                .isNull();
    }

    @Test
    void writesProblemForCmsPathsStrippingContextPath() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/app/cms/api/admin/media");
        req.setContextPath("/app");
        MockHttpServletResponse res = new MockHttpServletResponse();
        assertThat(resolver.resolveException(req, res, null, new MaxUploadSizeExceededException(1024))).isNotNull();
        assertThat(res.getStatus()).isEqualTo(413);
        assertThat(res.getContentType()).startsWith("application/problem+json");
        assertThat(res.getContentAsString()).contains("\"status\":413")
                .contains("File exceeds the upload limit of 1KB");
    }

    @Test
    void fallsBackToModuleLimitWhenHostLimitUnknown() throws Exception {
        MockHttpServletResponse res = new MockHttpServletResponse();
        resolver.resolveException(new MockHttpServletRequest("POST", "/cms/api/admin/media"), res, null,
                new MaxUploadSizeExceededException(-1));
        assertThat(res.getContentAsString()).contains("upload limit of 10MB");
    }
}
