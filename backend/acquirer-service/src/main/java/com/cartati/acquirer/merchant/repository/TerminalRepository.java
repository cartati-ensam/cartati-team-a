package com.cartati.acquirer.merchant.repository;

import com.cartati.acquirer.merchant.domain.Terminal;
import com.cartati.acquirer.merchant.domain.TerminalStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TerminalRepository extends JpaRepository<Terminal, UUID> {
    List<Terminal> findByMerchantId(UUID merchantId);

    long countByMerchantIdAndStatus(UUID merchantId, TerminalStatus status);
}
