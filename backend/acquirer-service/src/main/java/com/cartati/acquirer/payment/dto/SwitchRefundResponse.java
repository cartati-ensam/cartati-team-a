package com.cartati.acquirer.payment.dto;

import com.cartati.common.status.RefusalCode;
import com.cartati.common.status.TransactionStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * Response body matching switch-service.provides-to.acquirer-service.yaml (RefundResponse).
 */
public record SwitchRefundResponse(
        UUID refundId,
        UUID transactionId,
        TransactionStatus status,
        RefusalCode refusalCode,
        Instant respondedAt
) {
}
