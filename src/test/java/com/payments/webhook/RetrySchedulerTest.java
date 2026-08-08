package com.payments.webhook;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.payments.domain.WebhookDelivery;
import com.payments.domain.WebhookDeliveryStatus;
import com.payments.domain.WebhookEndpoint;
import com.payments.repository.WebhookDeliveryRepository;
import com.payments.repository.WebhookEndpointRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RetrySchedulerTest {

    @Mock
    private WebhookDeliveryRepository webhookDeliveryRepository;

    @Mock
    private WebhookEndpointRepository webhookEndpointRepository;

    @Mock
    private WebhookDispatcher webhookDispatcher;

    @InjectMocks
    private RetryScheduler retryScheduler;

    @Test
    void retriesFailedDeliveriesThatAreDue() {
        WebhookEndpoint endpoint = WebhookEndpoint.create(
                "https://merchant.example/webhooks", "secret", List.of("*"));
        WebhookDelivery delivery = WebhookDelivery.create(
                UUID.randomUUID(), "charge.succeeded", "{}");
        delivery.markFailed(500, "failed", Instant.now().minusSeconds(1));

        when(webhookDeliveryRepository.findByStatusAndNextRetryAtLessThanEqual(
                any(WebhookDeliveryStatus.class), any(Instant.class)))
                .thenReturn(List.of(delivery));
        when(webhookEndpointRepository.findById(delivery.getWebhookEndpointId()))
                .thenReturn(Optional.of(endpoint));

        retryScheduler.retryFailedDeliveries();

        verify(webhookDispatcher).dispatch(delivery, endpoint);
    }

    @Test
    void skipsDeliveryWhenEndpointIsMissingOrInactive() {
        WebhookDelivery delivery = WebhookDelivery.create(
                UUID.randomUUID(), "charge.succeeded", "{}");
        delivery.markFailed(500, "failed", Instant.now().minusSeconds(1));
        when(webhookDeliveryRepository.findByStatusAndNextRetryAtLessThanEqual(
                any(WebhookDeliveryStatus.class), any(Instant.class)))
                .thenReturn(List.of(delivery));
        when(webhookEndpointRepository.findById(delivery.getWebhookEndpointId()))
                .thenReturn(Optional.empty());

        retryScheduler.retryFailedDeliveries();

        org.mockito.Mockito.verifyNoInteractions(webhookDispatcher);
    }
}
