package com.cartati.acquirer.merchant.repository;

import com.cartati.acquirer.merchant.domain.MerchantRefund;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface MerchantRefundRepository extends JpaRepository<MerchantRefund, UUID> {

    @Query("""
            select coalesce(sum(r.amountMinor), 0)
            from MerchantRefund r
            where r.transactionId = :transactionId and r.status in :statuses
            """)
    long sumAmountByTransactionIdAndStatusIn(@Param("transactionId") UUID transactionId,
                                             @Param("statuses") Collection<String> statuses);

    List<MerchantRefund> findByTransactionIdAndStatusInOrderByCreatedAtAsc(
            UUID transactionId, Collection<String> statuses);

    List<MerchantRefund> findByMerchantIdAndStatusAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(
            String merchantId, String status, Instant from, Instant to);
}
