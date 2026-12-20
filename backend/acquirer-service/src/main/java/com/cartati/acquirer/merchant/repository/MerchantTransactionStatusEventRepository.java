package com.cartati.acquirer.merchant.repository;

import com.cartati.acquirer.merchant.domain.MerchantTransactionStatusEvent;
import com.cartati.common.status.TransactionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface MerchantTransactionStatusEventRepository
        extends JpaRepository<MerchantTransactionStatusEvent, UUID> {

    List<MerchantTransactionStatusEvent> findByTransactionIdOrderBySequenceAsc(UUID transactionId);

    @Query("""
            select coalesce(sum(e.capturedAmountMinor), 0)
            from MerchantTransactionStatusEvent e
            where e.merchantId = :merchantId
              and e.status = :status
              and e.occurredAt >= :from
              and e.occurredAt < :to
            """)
    long sumCapturedAmountByMerchantAndStatusAndOccurredAtBetween(
            @Param("merchantId") String merchantId,
            @Param("status") TransactionStatus status,
            @Param("from") Instant from,
            @Param("to") Instant to);
}
