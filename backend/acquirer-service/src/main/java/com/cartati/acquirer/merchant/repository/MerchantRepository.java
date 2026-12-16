package com.cartati.acquirer.merchant.repository;

import com.cartati.acquirer.merchant.domain.Merchant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface MerchantRepository extends JpaRepository<Merchant, UUID> {
    boolean existsByLegalId(String legalId);
    boolean existsByLegalIdAndIdNot(String legalId, UUID id);
}
