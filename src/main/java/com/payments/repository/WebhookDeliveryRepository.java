package com.payments.repository;

import com.payments.domain.WebhookDelivery;
import com.payments.domain.WebhookDeliveryStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WebhookDeliveryRepository extends JpaRepository<WebhookDelivery, UUID> {

    List<WebhookDelivery> findByStatusAndNextRetryAtBefore(WebhookDeliveryStatus status,
                                                             Instant now);

    List<WebhookDelivery> findByStatusAndNextRetryAtLessThanEqual(WebhookDeliveryStatus status,
                                                                    Instant now);
}
