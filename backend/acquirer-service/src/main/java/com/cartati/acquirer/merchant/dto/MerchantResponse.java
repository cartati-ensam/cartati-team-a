package com.cartati.acquirer.merchant.dto;

import com.cartati.acquirer.merchant.domain.MerchantStatus;

import java.time.Instant;
import java.util.UUID;

public record MerchantResponse(
        UUID id,
        String name,
        String legalId,
        MerchantStatus status,
        UUID ownerUserId,
        Instant createdAt
) {}
