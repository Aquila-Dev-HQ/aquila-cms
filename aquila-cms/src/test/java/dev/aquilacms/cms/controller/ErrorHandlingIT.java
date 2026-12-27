package dev.aquilacms.cms.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.testhost.TestHostApplication;
import dev.aquilacms.cms.support.AdminSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Error handling when the host has its own catch-all {@code @RestControllerAdvice} (HostAdvice, answers 500
 * "HOST-ADVICE" for any exception), and the shape of framework errors raised inside CMS controllers.
 */
@SpringBootTest(classes = TestHostApplication.class)
@AutoConfigureMockMvc
class ErrorHandlingIT {

    @Autowired MockMvc mvc;
    RequestPostProcessor admin;

    @BeforeEach
    void login() throws Exception {
        admin = AdminSession.login(mvc);
    }

    @Test
    void hostAdviceStillHandlesHostErrors() throws Exception {
        mvc.perform(get("/host/boom")).andExpect(status().isInternalServerError())
                .andExpect(content().string("HOST-ADVICE"));
    }

    @Test
    void cmsValidationIsNotTakenOverByHostAdvice() throws Exception {
        mvc.perform(post("/cms/api/admin/types/test-post/items").with(admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"data\":{\"title\":\"\"}}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.errors.title").exists());
    }

    @Test
    void cmsNotFoundIsNotTakenOverByHostAdvice() throws Exception {
        mvc.perform(get("/cms/media/999999/x.png")).andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }

    @Test
    void pathTypeMismatchIsAProblem400() throws Exception {
        mvc.perform(get("/cms/api/admin/media/abc/usage").with(admin)).andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void badEnumParameterIsAProblem400() throws Exception {
        mvc.perform(get("/cms/api/admin/types/test-post/items?status=FOO").with(admin)).andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }

    @Test
    void badMediaIdIsAProblem400() throws Exception {
        mvc.perform(get("/cms/media/abc/x.png")).andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }
}
