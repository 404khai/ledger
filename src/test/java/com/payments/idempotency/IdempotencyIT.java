package com.payments.idempotency;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.payments.repository.ChargeRepository;
import com.payments.repository.IdempotencyKeyRepository;
import com.payments.repository.PaymentEventRepository;
import com.payments.repository.WebhookDeliveryRepository;
import com.payments.repository.WebhookEndpointRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class IdempotencyIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ChargeRepository chargeRepository;

    @Autowired
    private IdempotencyKeyRepository idempotencyKeyRepository;

    @Autowired
    private PaymentEventRepository paymentEventRepository;

    @Autowired
    private WebhookDeliveryRepository webhookDeliveryRepository;

    @Autowired
    private WebhookEndpointRepository webhookEndpointRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @LocalServerPort
    private int port;

    @BeforeEach
    void cleanDatabase() {
        webhookDeliveryRepository.deleteAllInBatch();
        paymentEventRepository.deleteAll();
        idempotencyKeyRepository.deleteAll();
        webhookEndpointRepository.deleteAllInBatch();
        chargeRepository.deleteAll();
    }

    @Test
    void repeatedRequestReturnsTheCachedResponseAndCreatesOneCharge() throws Exception {
        String body = chargeBody(1_000L);
        ResponseEntity<String> first = post(body, "idem-replay");
        ResponseEntity<String> second = post(body, "idem-replay");

        assertEquals(200, first.getStatusCode().value());
        assertEquals(200, second.getStatusCode().value());
        assertEquals(first.getBody(), second.getBody());
        assertEquals("true", second.getHeaders().getFirst("Idempotency-Replayed"));
        assertEquals(1, chargeRepository.count());
        assertEquals(1, idempotencyKeyRepository.count());
    }

    @Test
    void reusingKeyWithDifferentBodyReturnsConflict() throws Exception {
        post(chargeBody(1_000L), "idem-body-mismatch");

        ResponseEntity<String> response = post(chargeBody(2_000L), "idem-body-mismatch");

        assertEquals(409, response.getStatusCode().value());
        assertEquals("idempotency_conflict", json(response).at("/error/code").asText());
        assertEquals(1, chargeRepository.count());
    }

    @Test
    void concurrentRequestsAllowOneOwnerAndRejectTheOther() throws Exception {
        String body = chargeBody(3_000L);
        CyclicBarrier barrier = new CyclicBarrier(2);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Callable<ResponseEntity<String>> request = () -> {
                barrier.await();
                return post(body, "idem-concurrent");
            };
            List<Future<ResponseEntity<String>>> futures = executor.invokeAll(List.of(request, request));
            List<Integer> statuses = new ArrayList<>();
            for (Future<ResponseEntity<String>> future : futures) {
                statuses.add(future.get().getStatusCode().value());
            }

            assertTrue(statuses.contains(200));
            assertTrue(statuses.contains(409));
            assertEquals(1, chargeRepository.count());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void requestWithoutAKeyIsProcessedNormally() {
        ResponseEntity<String> first = post(chargeBody(4_000L), null);
        ResponseEntity<String> second = post(chargeBody(5_000L), null);

        assertEquals(200, first.getStatusCode().value());
        assertEquals(200, second.getStatusCode().value());
        assertEquals(null, first.getHeaders().getFirst("Idempotency-Replayed"));
        assertEquals(2, chargeRepository.count());
        assertEquals(0, idempotencyKeyRepository.count());
    }

    private ResponseEntity<String> post(String body, String idempotencyKey) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Api-Key", "test_key");
        if (idempotencyKey != null) {
            headers.set("Idempotency-Key", idempotencyKey);
        }
        return restTemplate.exchange(
                "http://localhost:" + port + "/v1/charges",
                HttpMethod.POST,
                new HttpEntity<>(body, headers),
                String.class);
    }

    private JsonNode json(ResponseEntity<String> response) throws Exception {
        return objectMapper.readTree(response.getBody());
    }

    private static String chargeBody(long amount) {
        return "{\"amountInKobo\":" + amount
                + ",\"currency\":\"NGN\",\"cardNumber\":\"4242424200000000\"}";
    }
}
