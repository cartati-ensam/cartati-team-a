package com.cartati.acquirer.merchant.dto;

import java.time.Instant;
import java.util.UUID;

public record MerchantRefundResponse(
        UUID refundId,
        UUID transactionId,
        String status,
        String refusalCode,
        long amountMinor,
        String currency,
        long capturedMinor,
        long refundedMinor,
        Instant respondedAt
) {
}
