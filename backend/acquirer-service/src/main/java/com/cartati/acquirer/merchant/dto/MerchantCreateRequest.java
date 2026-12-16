package com.cartati.acquirer.merchant.dto;

import com.cartati.acquirer.merchant.domain.MerchantStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record MerchantCreateRequest(
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Size(max = 64) String legalId,
        MerchantStatus status,
        UUID ownerUserId
) {}
