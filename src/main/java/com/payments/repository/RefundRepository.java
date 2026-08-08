package com.payments.repository;

import com.payments.domain.Refund;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RefundRepository extends JpaRepository<Refund, UUID> {

    @Query("SELECT COALESCE(SUM(r.amountInKobo), 0) FROM Refund r WHERE r.chargeId = :chargeId")
    Long sumAmountByChargeId(@Param("chargeId") UUID chargeId);
}
