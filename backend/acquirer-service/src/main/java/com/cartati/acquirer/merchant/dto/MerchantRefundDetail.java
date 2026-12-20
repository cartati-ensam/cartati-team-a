package com.cartati.acquirer.merchant.dto;

import com.cartati.common.status.TransactionStatus;

import java.time.Instant;
import java.util.UUID;

/** A refund as shown in the MER-03 detail. Only decided refunds are exposed. */
public record MerchantRefundDetail(
        UUID refundId,
        String reference,
        Instant createdAt,
        String type,
        TransactionStatus status,
        long amountMinor
) {}
