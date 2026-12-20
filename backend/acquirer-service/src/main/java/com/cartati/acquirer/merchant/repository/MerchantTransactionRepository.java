package com.cartati.acquirer.merchant.repository;

import com.cartati.acquirer.merchant.domain.MerchantTransaction;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface MerchantTransactionRepository
        extends JpaRepository<MerchantTransaction, UUID>, JpaSpecificationExecutor<MerchantTransaction> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from MerchantTransaction t where t.transactionId = :id")
    Optional<MerchantTransaction> findByIdForUpdate(@Param("id") UUID id);
}
