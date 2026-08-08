package com.payments.repository;

import com.payments.domain.PaymentEvent;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentEventRepository extends JpaRepository<PaymentEvent, UUID> {

    List<PaymentEvent> findByEntityIdAndEntityTypeOrderByCreatedAtAsc(UUID entityId,
                                                                        String entityType);
}
