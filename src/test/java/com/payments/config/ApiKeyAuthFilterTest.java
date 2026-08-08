package com.payments.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

class ApiKeyAuthFilterTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ProtectedController())
                .addFilters(new ApiKeyAuthFilter(new ObjectMapper(), "test_key"))
                .build();
    }

    @Test
    void rejectsRequestsWithoutAnApiKey() throws Exception {
        mockMvc.perform(get("/protected"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("authentication_error"))
                .andExpect(jsonPath("$.error.message").value("Missing or invalid API key."));
    }

    @Test
    void rejectsRequestsWithAnInvalidApiKey() throws Exception {
        mockMvc.perform(get("/protected").header("X-Api-Key", "wrong_key"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("authentication_error"));
    }

    @Test
    void allowsRequestsWithTheConfiguredApiKey() throws Exception {
        mockMvc.perform(get("/protected").header("X-Api-Key", "test_key"))
                .andExpect(status().isOk());
    }

    @Test
    void excludesHealthEndpointFromAuthentication() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());
    }

    @RestController
    static class ProtectedController {

        @GetMapping("/protected")
        void protectedEndpoint() {
        }

        @GetMapping("/actuator/health")
        void health() {
        }
    }
}
