package com.payments.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.payments.domain.Charge;
import com.payments.dto.request.CreateRefundRequest;
import com.payments.dto.response.ErrorResponse;
import com.payments.dto.response.RefundResponse;
import com.payments.repository.ChargeRepository;
import com.payments.repository.PaymentEventRepository;
import com.payments.repository.RefundRepository;
import com.payments.repository.WebhookDeliveryRepository;
import com.payments.repository.WebhookEndpointRepository;
import java.util.UUID;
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
class RefundControllerIT {

    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ChargeRepository chargeRepository;

    @Autowired
    private RefundRepository refundRepository;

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
        refundRepository.deleteAllInBatch();
        webhookEndpointRepository.deleteAllInBatch();
        chargeRepository.deleteAllInBatch();
    }

    @Test
    void createsFullRefundForSucceededCharge() {
        Charge charge = persistSucceededCharge(1_000L);

        ResponseEntity<RefundResponse> response = postRefund(
                new CreateRefundRequest(charge.getId(), 1_000L, "Customer request"));

        assertEquals(200, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertEquals(1_000L, response.getBody().amountInKobo());
        assertEquals("SUCCEEDED", response.getBody().status());
    }

    @Test
    void createsPartialRefund() {
        Charge charge = persistSucceededCharge(1_000L);

        ResponseEntity<RefundResponse> response = postRefund(
                new CreateRefundRequest(charge.getId(), 500L, "Partial refund"));

        assertEquals(200, response.getStatusCode().value());
        assertEquals(500L, response.getBody().amountInKobo());
    }

    @Test
    void allowsTwoPartialRefundsThatEqualChargeAmount() {
        Charge charge = persistSucceededCharge(1_000L);

        ResponseEntity<RefundResponse> first = postRefund(
                new CreateRefundRequest(charge.getId(), 400L, "First partial refund"));
        ResponseEntity<RefundResponse> second = postRefund(
                new CreateRefundRequest(charge.getId(), 600L, "Second partial refund"));

        assertEquals(200, first.getStatusCode().value());
        assertEquals(200, second.getStatusCode().value());
    }

    @Test
    void rejectsRefundThatExceedsChargeAmount() {
        Charge charge = persistSucceededCharge(1_000L);

        ResponseEntity<ErrorResponse> response = restTemplate.exchange(
                url("/v1/refunds"), HttpMethod.POST,
                authenticatedEntity(new CreateRefundRequest(charge.getId(), 1_001L, null)),
                ErrorResponse.class);

        assertEquals(400, response.getStatusCode().value());
        assertEquals("charge_already_refunded", response.getBody().error().code());
    }

    @Test
    void rejectsRefundForFailedCharge() {
        Charge charge = persistFailedCharge();

        ResponseEntity<ErrorResponse> response = restTemplate.exchange(
                url("/v1/refunds"), HttpMethod.POST,
                authenticatedEntity(new CreateRefundRequest(charge.getId(), 100L, null)),
                ErrorResponse.class);

        assertEquals(400, response.getStatusCode().value());
        assertEquals("charge_not_succeeded", response.getBody().error().code());
    }

    @Test
    void rejectsRefundForUnknownCharge() {
        ResponseEntity<ErrorResponse> response = restTemplate.exchange(
                url("/v1/refunds"), HttpMethod.POST,
                authenticatedEntity(new CreateRefundRequest(UUID.randomUUID(), 100L, null)),
                ErrorResponse.class);

        assertEquals(404, response.getStatusCode().value());
        assertEquals("resource_not_found", response.getBody().error().code());
    }

    @Test
    void retrievesExistingRefund() {
        Charge charge = persistSucceededCharge(1_000L);
        ResponseEntity<RefundResponse> created = postRefund(
                new CreateRefundRequest(charge.getId(), 250L, "Customer request"));

        ResponseEntity<RefundResponse> response = restTemplate.exchange(
                url("/v1/refunds/" + created.getBody().id()), HttpMethod.GET,
                authenticatedEntity(null), RefundResponse.class);

        assertEquals(200, response.getStatusCode().value());
        assertEquals(250L, response.getBody().amountInKobo());
    }

    private Charge persistSucceededCharge(long amountInKobo) {
        Charge charge = Charge.create(UUID.randomUUID(), amountInKobo, "NGN", "0000", null, null);
        charge.markSucceeded();
        return chargeRepository.saveAndFlush(charge);
    }

    private Charge persistFailedCharge() {
        Charge charge = Charge.create(UUID.randomUUID(), 1_000L, "NGN", "1111", null, null);
        charge.markFailed("card_declined", "The card was declined.");
        return chargeRepository.saveAndFlush(charge);
    }

    private ResponseEntity<RefundResponse> postRefund(CreateRefundRequest request) {
        return restTemplate.exchange(url("/v1/refunds"), HttpMethod.POST,
                authenticatedEntity(request), RefundResponse.class);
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
