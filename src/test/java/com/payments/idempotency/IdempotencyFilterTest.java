package com.payments.idempotency;

import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.payments.domain.IdempotencyKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@ExtendWith(MockitoExtension.class)
class IdempotencyFilterTest {

    private static final String PATH = "/v1/charges";
    private static final String BODY = "{\"amountInKobo\":1000}";

    @Mock
    private IdempotencyStore store;

    private AtomicInteger controllerCalls;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        controllerCalls = new AtomicInteger();
        mockMvc = MockMvcBuilders.standaloneSetup(new ChargeLikeController(controllerCalls))
                .addFilters(new IdempotencyFilter(store, new ObjectMapper()))
                .build();
    }

    @Test
    void requestsWithoutAKeyPassThroughNormally() throws Exception {
        mockMvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.calls", equalTo(1)));

        assertEquals(1, controllerCalls.get());
        verify(store, never()).findActiveKey(any());
    }

    @Test
    void newKeyIsCompletedWithTheResponseBody() throws Exception {
        IdempotencyKey key = key();
        when(store.findActiveKey("key-1")).thenReturn(Optional.empty());
        when(store.startRequest("key-1", PATH, sha256(BODY.getBytes(StandardCharsets.UTF_8))))
                .thenReturn(key);

        mockMvc.perform(post(PATH).header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.calls", equalTo(1)));

        verify(store).completeRequest(eq("key-1"), eq(200), eq("{\"calls\":1}"));
        assertEquals(1, controllerCalls.get());
    }

    @Test
    void completedKeyIsReplayedWithoutCallingTheController() throws Exception {
        IdempotencyKey key = key();
        key.complete(200, "{\"cached\":true}");
        when(store.findActiveKey("key-1")).thenReturn(Optional.of(key));

        mockMvc.perform(post(PATH).header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotency-Replayed", "true"))
                .andExpect(content -> assertEquals("{\"cached\":true}", content.getResponse().getContentAsString()));

        assertEquals(0, controllerCalls.get());
        verify(store, never()).completeRequest(any(), any(Integer.class), any());
    }

    @Test
    void sameKeyWithDifferentBodyIsRejected() throws Exception {
        IdempotencyKey key = key();
        when(store.findActiveKey("key-1")).thenReturn(Optional.of(key));

        mockMvc.perform(post(PATH).header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountInKobo\":2000}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("idempotency_conflict"));

        assertEquals(0, controllerCalls.get());
    }

    @Test
    void inFlightKeyIsRejected() throws Exception {
        IdempotencyKey key = key();
        when(store.findActiveKey("key-1")).thenReturn(Optional.of(key));

        mockMvc.perform(post(PATH).header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("idempotency_conflict"));

        assertEquals(0, controllerCalls.get());
    }

    private static IdempotencyKey key() {
        return IdempotencyKey.create("key-1", PATH,
                sha256(BODY.getBytes(StandardCharsets.UTF_8)), Instant.now().plusSeconds(60));
    }

    private static String sha256(byte[] body) {
        try {
            return java.util.HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(body));
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new AssertionError(exception);
        }
    }

    @RestController
    static class ChargeLikeController {

        private final AtomicInteger calls;

        ChargeLikeController(AtomicInteger calls) {
            this.calls = calls;
        }

        @PostMapping(PATH)
        String create(@RequestBody String ignored) {
            return "{\"calls\":" + calls.incrementAndGet() + "}";
        }
    }
}
