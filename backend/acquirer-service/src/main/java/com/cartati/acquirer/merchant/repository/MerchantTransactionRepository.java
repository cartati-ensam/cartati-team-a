package com.cartati.acquirer.merchant.repository;

import com.cartati.acquirer.merchant.domain.MerchantTransaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.UUID;

public interface MerchantTransactionRepository
        extends JpaRepository<MerchantTransaction, UUID>, JpaSpecificationExecutor<MerchantTransaction> {
}
