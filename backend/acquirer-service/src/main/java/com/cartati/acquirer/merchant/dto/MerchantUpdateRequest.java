package com.cartati.acquirer.merchant.dto;

import com.cartati.acquirer.merchant.domain.MerchantStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record MerchantUpdateRequest(
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Size(max = 64) String legalId,
        @NotNull MerchantStatus status,
        UUID ownerUserId
) {}
