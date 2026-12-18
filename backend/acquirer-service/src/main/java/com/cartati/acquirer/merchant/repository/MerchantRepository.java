package com.cartati.acquirer.merchant.repository;

import com.cartati.acquirer.merchant.domain.Merchant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface MerchantRepository extends JpaRepository<Merchant, UUID> {
    boolean existsByLegalId(String legalId);
    boolean existsByLegalIdAndIdNot(String legalId, UUID id);

    /** MER-01: the merchant linked to the connected user (gateway's X-User-Id). */
    Optional<Merchant> findByOwnerUserId(UUID ownerUserId);
}
