package com.cartati.acquirer.repository;

import com.cartati.acquirer.domain.PaymentStatusHistory;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentStatusHistoryRepository extends JpaRepository<PaymentStatusHistory, UUID> {

    List<PaymentStatusHistory> findByTransactionIdOrderByCreatedAtAsc(UUID transactionId);
}
