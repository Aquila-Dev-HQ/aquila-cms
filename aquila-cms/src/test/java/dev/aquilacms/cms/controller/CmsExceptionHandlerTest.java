package dev.aquilacms.cms.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.aquilacms.cms.service.CmsConflictException;
import dev.aquilacms.cms.service.CmsNotFoundException;
import dev.aquilacms.cms.service.CmsValidationException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Standalone MockMvc (no Spring context): just a throwing controller plus the advice. The controller lives in
 * dev.aquilacms.cms.controller so the advice's basePackages restriction applies to it.
 */
class CmsExceptionHandlerTest {

    @RestController
    static class Thrower {
        @GetMapping("/t/validation") String v() { throw new CmsValidationException(Map.of("title", "required")); }
        @GetMapping("/t/missing") String m() { throw new CmsNotFoundException("no such entry"); }
        @GetMapping("/t/conflict") String c() { throw new CmsConflictException("type has entries"); }
        @GetMapping("/t/multipart") String mp() { throw new org.springframework.web.multipart.MaxUploadSizeExceededException(1048576); }
        @GetMapping("/t/boom") String b() { throw new IllegalStateException("secret internal detail"); }
        @GetMapping("/t/integrity") String i() { throw new DataIntegrityViolationException("uq_slug"); }
    }

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new Thrower())
            .setControllerAdvice(new CmsExceptionHandler()).build();

    @Test
    void validationIs400WithErrors() throws Exception {
        mvc.perform(get("/t/validation")).andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.errors.title").value("required"));
    }

    @Test
    void notFoundIs404() throws Exception {
        mvc.perform(get("/t/missing")).andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value("no such entry"));
    }

    @Test
    void conflictIs409() throws Exception {
        mvc.perform(get("/t/conflict")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("type has entries"));
    }

    @Test
    void integrityViolationIs409() throws Exception {
        mvc.perform(get("/t/integrity")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("conflicting change"));
    }

    @Test
    void multipartLimitIs413WithLimitInDetail() throws Exception {
        mvc.perform(get("/t/multipart")).andExpect(status().isPayloadTooLarge())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value("File exceeds the upload limit of 1MB"));
    }

    @Test
    void unexpectedExceptionIs500ProblemWithoutLeakingTheMessage() throws Exception {
        mvc.perform(get("/t/boom")).andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.detail").value("Unexpected error"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("secret"))));
    }

    @Test
    void resolverAndAdviceAgreeOnThe413Title() throws Exception {
        var advice = mvc.perform(get("/t/multipart")).andReturn().getResponse().getContentAsString();
        var resolverResponse = new org.springframework.mock.web.MockHttpServletResponse();
        new dev.aquilacms.cms.config.CmsUploadLimitExceptionResolver(new dev.aquilacms.cms.config.AquilaCmsProperties(
                true, "CMS", null, new dev.aquilacms.cms.config.AquilaCmsProperties.Media(null,
                org.springframework.util.unit.DataSize.ofMegabytes(10)), null, null))
                .resolveException(new org.springframework.mock.web.MockHttpServletRequest("GET", "/cms/t/multipart"),
                        resolverResponse, null,
                        new org.springframework.web.multipart.MaxUploadSizeExceededException(1048576));
        var resolver = resolverResponse.getContentAsString();
        var mapper = tools.jackson.databind.json.JsonMapper.builder().build();
        org.assertj.core.api.Assertions.assertThat(mapper.readTree(resolver).get("title").asString())
                .isEqualTo("Content Too Large")
                .isEqualTo(mapper.readTree(advice).get("title").asString());
        org.assertj.core.api.Assertions.assertThat(mapper.readTree(resolver).get("instance").asString())
                .isEqualTo("/cms/t/multipart");
    }
}
