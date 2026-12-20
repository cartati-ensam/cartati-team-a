package com.cartati.acquirer.payment.service;

import com.cartati.common.status.RefusalCode;
import com.cartati.common.status.TransactionStatus;
import java.time.Instant;
import java.util.UUID;

/** Result of a switch refund call (module boundary-safe). */
public record SwitchRefundResult(
        UUID refundId,
        UUID transactionId,
        TransactionStatus status,
        RefusalCode refusalCode,
        Instant respondedAt
) {
}
