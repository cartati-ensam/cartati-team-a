package com.cartati.merchant.dto;

import com.cartati.merchant.domain.TerminalStatus;
import com.cartati.merchant.domain.TerminalType;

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
