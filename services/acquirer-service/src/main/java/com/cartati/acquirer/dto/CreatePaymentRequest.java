package com.cartati.acquirer.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

public record CreatePaymentRequest(
        @NotBlank String idempotencyKey,
        @NotNull UUID merchantId,
        UUID terminalId,
        @NotNull @Min(1) Long amountMinor,
        @NotBlank @Pattern(regexp = "^[A-Z]{3}$") String currency,
        @NotBlank @Pattern(regexp = "^[0-9]{13,19}$") String pan,
        @NotBlank @Pattern(regexp = "^(0[1-9]|1[0-2])/[0-9]{2}$") String expiry,
        @Pattern(regexp = "^[0-9]{3}$") String cvv,
        String channel
) {
}
