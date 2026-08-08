package com.payments.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.payments.dto.request.CreateChargeRequest;
import com.payments.dto.response.ChargeResponse;
import com.payments.dto.response.ErrorResponse;
import com.payments.dto.response.PaymentEventResponse;
import com.payments.repository.ChargeRepository;
import com.payments.repository.PaymentEventRepository;
import com.payments.repository.WebhookDeliveryRepository;
import com.payments.repository.WebhookEndpointRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.ParameterizedTypeReference;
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
class ChargeControllerIT {

    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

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

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @BeforeEach
    void cleanDatabase() {
        webhookDeliveryRepository.deleteAllInBatch();
        paymentEventRepository.deleteAllInBatch();
        webhookEndpointRepository.deleteAllInBatch();
        chargeRepository.deleteAllInBatch();
    }

    @Test
    void createsSuccessfulCharge() {
        ResponseEntity<ChargeResponse> response = postCharge(
                new CreateChargeRequest(1_000L, "NGN", "4242424200000000", "Successful charge"));

        assertEquals(200, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertEquals("SUCCEEDED", response.getBody().status());
    }

    @Test
    void createsDeclinedCharge() {
        ResponseEntity<ChargeResponse> response = postCharge(
                new CreateChargeRequest(1_000L, "NGN", "4242424211110000", null));

        assertEquals(200, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertEquals("FAILED", response.getBody().status());
        assertEquals("card_declined", response.getBody().failureCode());
    }

    @Test
    void createsInsufficientFundsCharge() {
        ResponseEntity<ChargeResponse> response = postCharge(
                new CreateChargeRequest(1_000L, "NGN", "4242424222220000", null));

        assertEquals(200, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertEquals("FAILED", response.getBody().status());
        assertEquals("insufficient_funds", response.getBody().failureCode());
    }

    @Test
    void retrievesExistingCharge() {
        ResponseEntity<ChargeResponse> created = postCharge(
                new CreateChargeRequest(1_000L, "NGN", "4242424200000000", null));
        UUID chargeId = created.getBody().id();

        ResponseEntity<ChargeResponse> response = restTemplate.exchange(
                url("/v1/charges/" + chargeId), HttpMethod.GET, authenticatedEntity(null), ChargeResponse.class);

        assertEquals(200, response.getStatusCode().value());
        assertEquals(chargeId, response.getBody().id());
    }

    @Test
    void returnsNotFoundForUnknownCharge() {
        ResponseEntity<ErrorResponse> response = restTemplate.exchange(
                url("/v1/charges/" + UUID.randomUUID()), HttpMethod.GET,
                authenticatedEntity(null), ErrorResponse.class);

        assertEquals(404, response.getStatusCode().value());
        assertEquals("resource_not_found", response.getBody().error().code());
    }

    @Test
    void rejectsCreateWithoutApiKey() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<ErrorResponse> response = restTemplate.exchange(
                url("/v1/charges"), HttpMethod.POST,
                new HttpEntity<>(new CreateChargeRequest(1_000L, "NGN", "4242424200000000", null), headers),
                ErrorResponse.class);

        assertEquals(401, response.getStatusCode().value());
        assertEquals("authentication_error", response.getBody().error().code());
    }

    @Test
    void listsChargeEventsInCreationOrder() {
        ResponseEntity<ChargeResponse> created = postCharge(
                new CreateChargeRequest(1_000L, "NGN", "4242424200000000", null));
        UUID chargeId = created.getBody().id();

        ResponseEntity<List<PaymentEventResponse>> response = restTemplate.exchange(
                url("/v1/charges/" + chargeId + "/events"), HttpMethod.GET,
                authenticatedEntity(null), new ParameterizedTypeReference<>() {
                });

        assertEquals(200, response.getStatusCode().value());
        List<String> eventTypes = response.getBody().stream().map(PaymentEventResponse::eventType).toList();
        assertEquals(List.of("charge.created", "charge.succeeded"), eventTypes);
        assertTrue(paymentEventRepository.count() >= 2);
    }

    private ResponseEntity<ChargeResponse> postCharge(CreateChargeRequest request) {
        return restTemplate.exchange(url("/v1/charges"), HttpMethod.POST,
                authenticatedEntity(request), ChargeResponse.class);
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

    @LocalServerPort
    private int port;
}
