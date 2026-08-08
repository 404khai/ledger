package com.payments.webhook;

import com.payments.domain.WebhookDelivery;
import com.payments.domain.WebhookDeliveryStatus;
import com.payments.repository.WebhookDeliveryRepository;
import com.payments.repository.WebhookEndpointRepository;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class RetryScheduler {

    private static final Logger log = LoggerFactory.getLogger(RetryScheduler.class);

    private final WebhookDeliveryRepository webhookDeliveryRepository;
    private final WebhookEndpointRepository webhookEndpointRepository;
    private final WebhookDispatcher webhookDispatcher;

    public RetryScheduler(WebhookDeliveryRepository webhookDeliveryRepository,
                          WebhookEndpointRepository webhookEndpointRepository,
                          WebhookDispatcher webhookDispatcher) {
        this.webhookDeliveryRepository = webhookDeliveryRepository;
        this.webhookEndpointRepository = webhookEndpointRepository;
        this.webhookDispatcher = webhookDispatcher;
    }

    @Scheduled(fixedDelay = 30_000)
    public void retryFailedDeliveries() {
        List<WebhookDelivery> deliveries = webhookDeliveryRepository
                .findByStatusAndNextRetryAtLessThanEqual(WebhookDeliveryStatus.FAILED, Instant.now());
        for (WebhookDelivery delivery : deliveries) {
            webhookEndpointRepository.findById(delivery.getWebhookEndpointId())
                    .filter(endpoint -> endpoint.getActive())
                    .ifPresent(endpoint -> {
                        log.info("Retrying webhook delivery {} at attempt {}",
                                delivery.getId(), delivery.getAttemptCount() + 1);
                        webhookDispatcher.dispatch(delivery, endpoint);
                    });
        }
    }
}
