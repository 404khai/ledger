package com.payments.exception;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import java.util.UUID;

class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ExceptionThrowingController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void handlesPaymentExceptionWithItsCodeMessageAndStatus() throws Exception {
        mockMvc.perform(get("/payment-exception"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("idempotency_conflict"))
                .andExpect(jsonPath("$.error.message").value("The request is already in flight."))
                .andExpect(jsonPath("$.error.param").doesNotExist());
    }

    @Test
    void handlesValidationErrorsWithTheFirstFieldAndMessage() throws Exception {
        mockMvc.perform(post("/validation")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("invalid_request"))
                .andExpect(jsonPath("$.error.message").value("name is required"))
                .andExpect(jsonPath("$.error.param").value("name"));
    }

    @Test
    void handlesUnexpectedThrowablesAsInternalErrors() throws Exception {
        mockMvc.perform(get("/unexpected"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error.code").value("internal_error"))
                .andExpect(jsonPath("$.error.message").value("An unexpected error occurred."))
                .andExpect(jsonPath("$.error.param").doesNotExist());
    }

    @Test
    void handlesMalformedPathUuidAsInvalidRequest() throws Exception {
        mockMvc.perform(get("/typed/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("invalid_request"))
                .andExpect(jsonPath("$.error.param").value("id"));
    }

    @RestController
    static class ExceptionThrowingController {

        @GetMapping("/payment-exception")
        void paymentException() {
            throw new IdempotencyConflictException("The request is already in flight.");
        }

        @PostMapping("/validation")
        void validation(@Valid @RequestBody ValidationRequest request) {
        }

        @GetMapping("/unexpected")
        void unexpected() {
            throw new IllegalStateException("Unexpected failure");
        }

        @GetMapping("/typed/{id}")
        void typed(@PathVariable UUID id) {
        }
    }

    record ValidationRequest(@NotBlank(message = "name is required") String name) {
    }
}
