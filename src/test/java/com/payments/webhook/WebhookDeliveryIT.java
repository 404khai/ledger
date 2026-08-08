package com.payments.webhook;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.payments.domain.WebhookDelivery;
import com.payments.domain.WebhookDeliveryStatus;
import com.payments.domain.WebhookEndpoint;
import com.payments.dto.request.CreateChargeRequest;
import com.payments.dto.request.RegisterWebhookEndpointRequest;
import com.payments.dto.response.ChargeResponse;
import com.payments.dto.response.WebhookEndpointResponse;
import com.payments.repository.ChargeRepository;
import com.payments.repository.PaymentEventRepository;
import com.payments.repository.WebhookDeliveryRepository;
import com.payments.repository.WebhookEndpointRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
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
class WebhookDeliveryIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");

    private static MockWebServer mockWebServer;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ChargeRepository chargeRepository;

    @Autowired
    private PaymentEventRepository paymentEventRepository;

    @Autowired
    private WebhookDeliveryRepository webhookDeliveryRepository;

    @Autowired
    private WebhookEndpointRepository webhookEndpointRepository;

    @Autowired
    private RetryScheduler retryScheduler;

    @Autowired
    private WebhookDispatcher webhookDispatcher;

    @LocalServerPort
    private int port;

    @BeforeAll
    static void startMockWebServer() throws Exception {
        mockWebServer = new MockWebServer();
        mockWebServer.start();
    }

    @AfterAll
    static void stopMockWebServer() throws Exception {
        mockWebServer.shutdown();
    }

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @BeforeEach
    void cleanDatabase() {
        webhookDeliveryRepository.deleteAllInBatch();
        paymentEventRepository.deleteAllInBatch();
        chargeRepository.deleteAllInBatch();
        webhookEndpointRepository.deleteAllInBatch();
    }

    @Test
    void registersEndpointAndDeliversSuccessfulChargeEventWithSignature() throws Exception {
        mockWebServer.enqueue(new MockResponse().setResponseCode(200).setBody("accepted"));
        WebhookEndpoint endpoint = registerEndpoint("charge.succeeded");

        ResponseEntity<ChargeResponse> chargeResponse = createSuccessfulCharge();
        assertEquals(200, chargeResponse.getStatusCode().value());

        RecordedRequest request = mockWebServer.takeRequest(10, java.util.concurrent.TimeUnit.SECONDS);
        assertNotNull(request);
        assertEquals("charge.succeeded", request.getHeader("X-Payments-Event"));
        assertEquals("application/json", request.getHeader("Content-Type").split(";")[0]);
        assertEquals(
                new WebhookSigner().sign(request.getBody().readUtf8(), endpoint.getSecret()),
                request.getHeader("X-Payments-Signature"));

        WebhookDelivery delivery = awaitDelivery(item ->
                item.getStatus() == WebhookDeliveryStatus.DELIVERED);
        assertEquals(1, delivery.getAttemptCount());
    }

    @Test
    void recordsFailureAndSchedulesFirstRetryAfterTenSeconds() throws Exception {
        mockWebServer.enqueue(new MockResponse().setResponseCode(500).setBody("failed"));
        registerEndpoint("charge.succeeded");

        createSuccessfulCharge();
        assertNotNull(mockWebServer.takeRequest(10, java.util.concurrent.TimeUnit.SECONDS));

        WebhookDelivery delivery = awaitDelivery(item ->
                item.getStatus() == WebhookDeliveryStatus.FAILED);
        assertEquals(1, delivery.getAttemptCount());
        assertNotNull(delivery.getNextRetryAt());
        assertTrue(Duration.between(Instant.now(), delivery.getNextRetryAt()).compareTo(Duration.ofSeconds(8)) > 0);
        assertTrue(Duration.between(Instant.now(), delivery.getNextRetryAt()).compareTo(Duration.ofSeconds(12)) < 0);
    }

    @Test
    void retrySchedulerDispatchesDueFailureSuccessfully() throws Exception {
        WebhookEndpoint endpoint = registerEndpoint("charge.succeeded");
        WebhookDelivery delivery = WebhookDelivery.create(endpoint.getId(), "charge.succeeded", "{}");
        delivery.markFailed(500, "failed", Instant.now().minusSeconds(1));
        webhookDeliveryRepository.saveAndFlush(delivery);
        mockWebServer.enqueue(new MockResponse().setResponseCode(204));

        retryScheduler.retryFailedDeliveries();

        assertNotNull(mockWebServer.takeRequest(10, java.util.concurrent.TimeUnit.SECONDS));
        WebhookDelivery retried = awaitDelivery(item ->
                item.getStatus() == WebhookDeliveryStatus.DELIVERED);
        assertEquals(2, retried.getAttemptCount());
    }

    @Test
    void eighthFailureIsTerminalAndDoesNotScheduleAnotherRetry() throws Exception {
        WebhookEndpoint endpoint = registerEndpoint("charge.succeeded");
        WebhookDelivery delivery = WebhookDelivery.create(endpoint.getId(), "charge.succeeded", "{}");
        for (int attempt = 0; attempt < 7; attempt++) {
            delivery.markFailed(500, "failed", Instant.now().minusSeconds(1));
        }
        webhookDeliveryRepository.saveAndFlush(delivery);
        mockWebServer.enqueue(new MockResponse().setResponseCode(500).setBody("failed"));

        webhookDispatcher.dispatch(delivery, endpoint);

        assertNotNull(mockWebServer.takeRequest(10, java.util.concurrent.TimeUnit.SECONDS));
        WebhookDelivery terminal = awaitDelivery(item -> item.getAttemptCount() == 8);
        assertEquals(WebhookDeliveryStatus.FAILED, terminal.getStatus());
        assertFalse(terminal.isRetryable());
        assertEquals(null, terminal.getNextRetryAt());
    }

    @Test
    void deleteEndpointSoftDeactivatesIt() {
        WebhookEndpoint endpoint = registerEndpoint("*");

        ResponseEntity<Void> response = restTemplate.exchange(
                url("/v1/webhook-endpoints/" + endpoint.getId()),
                HttpMethod.DELETE,
                authenticatedEntity(null),
                Void.class);

        assertEquals(204, response.getStatusCode().value());
        assertFalse(webhookEndpointRepository.findById(endpoint.getId()).orElseThrow().getActive());
    }

    private WebhookEndpoint registerEndpoint(String event) {
        ResponseEntity<WebhookEndpointResponse> response = restTemplate.exchange(
                url("/v1/webhook-endpoints"),
                HttpMethod.POST,
                authenticatedEntity(new RegisterWebhookEndpointRequest(
                        mockWebServer.url("/events").toString(), List.of(event))),
                WebhookEndpointResponse.class);
        assertEquals(200, response.getStatusCode().value());
        UUID endpointId = response.getBody().id();
        return webhookEndpointRepository.findById(endpointId).orElseThrow();
    }

    private ResponseEntity<ChargeResponse> createSuccessfulCharge() {
        return restTemplate.exchange(
                url("/v1/charges"),
                HttpMethod.POST,
                authenticatedEntity(new CreateChargeRequest(
                        1_000L, "NGN", "4242424200000000", "Webhook test charge")),
                ChargeResponse.class);
    }

    private WebhookDelivery awaitDelivery(Predicate<WebhookDelivery> condition) throws InterruptedException {
        Instant deadline = Instant.now().plusSeconds(10);
        while (Instant.now().isBefore(deadline)) {
            List<WebhookDelivery> deliveries = webhookDeliveryRepository.findAll();
            if (deliveries.size() == 1 && condition.test(deliveries.get(0))) {
                return deliveries.get(0);
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Timed out waiting for webhook delivery state");
    }

    private <T> HttpEntity<T> authenticatedEntity(T body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Api-Key", "test_key");
        return new HttpEntity<>(body, headers);
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }
}
