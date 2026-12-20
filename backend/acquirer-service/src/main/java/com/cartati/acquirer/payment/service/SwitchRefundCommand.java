package com.cartati.acquirer.payment.service;

import java.util.UUID;

/** Input for a switch refund call (module boundary-safe). */
public record SwitchRefundCommand(
        UUID refundId,
        UUID transactionId,
        Long amountMinor,
        String currency,
        String reason,
        String requestedAt
) {
}
