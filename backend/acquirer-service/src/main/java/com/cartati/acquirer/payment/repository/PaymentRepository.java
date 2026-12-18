package com.cartati.acquirer.payment.repository;

import com.cartati.acquirer.payment.domain.Payment;
import com.cartati.common.status.TransactionStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    Optional<Payment> findByIdempotencyKey(String idempotencyKey);

    List<Payment> findTop20ByStatusOrderByCreatedAtAsc(TransactionStatus status);
}
