package com.cartati.merchant.repository;

import com.cartati.merchant.domain.Merchant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface MerchantRepository extends JpaRepository<Merchant, UUID> {
    boolean existsByLegalId(String legalId);
    boolean existsByLegalIdAndIdNot(String legalId, UUID id);
}
