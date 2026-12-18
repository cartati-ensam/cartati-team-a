package com.cartati.acquirer.merchant.dto;

import com.cartati.common.status.RefusalCode;
import com.cartati.common.status.TransactionStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * Body of transaction.status.changed (contracts/events/transaction.status.changed.schema.json).
 * Unknown fields are ignored by Jackson, as required by the 1.x compatibility rule.
 */
public record TransactionStatusChangedEvent(
        UUID eventId,
        String eventType,
        String schemaVersion,
        Instant occurredAt,
        UUID transactionId,
        long sequence,
        String merchantId,
        String terminalId,
        TransactionStatus previousStatus,
        TransactionStatus status,
        RefusalCode refusalCode,
        String authorizationCode,
        long amountMinor,
        long capturedAmountMinor,
        String currency,
        String maskedPan
) {}
