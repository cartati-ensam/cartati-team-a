package com.cartati.acquirer.payment.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

public record SimulatedPaymentResponse(
        UUID transactionId,
        @Schema(example = "497010******1234")
        String maskedPan,
        Long amountMinor,
        String currency,
        String merchantId,
        @Schema(description = "Simulated terminal submission status.", example = "RECEIVED")
        String status,
        Instant receivedAt
) {
}
