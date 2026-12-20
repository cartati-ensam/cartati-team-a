package com.cartati.acquirer.payment.dto;

import java.util.UUID;

/**
 * Request body matching switch-service.provides-to.acquirer-service.yaml (RefundRequest).
 */
public record SwitchRefundRequest(
        UUID refundId,
        UUID transactionId,
        Long amountMinor,
        String currency,
        String reason,
        String requestedAt
) {
}
