package com.cartati.acquirer.merchant.dto;

import com.cartati.acquirer.merchant.domain.TerminalStatus;
import com.cartati.acquirer.merchant.domain.TerminalType;

import java.time.Instant;
import java.util.UUID;

public record TerminalResponse(
        UUID id,
        UUID merchantId,
        String label,
        TerminalType type,
        TerminalStatus status,
        Instant createdAt
) {}
