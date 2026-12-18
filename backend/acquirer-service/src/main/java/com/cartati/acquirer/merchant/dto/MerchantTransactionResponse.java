package com.cartati.acquirer.merchant.dto;

import com.cartati.acquirer.merchant.domain.MerchantTransactionChannel;
import com.cartati.common.status.RefusalCode;
import com.cartati.common.status.TransactionStatus;

import java.time.Instant;
import java.util.UUID;

/** One row of GET /api/merchants/{merchantId}/transactions (MER-02). Masked PAN only. */
public record MerchantTransactionResponse(
        UUID transactionId,
        String reference,
        Instant createdAt,
        String maskedPan,
        String terminalId,
        String terminalLabel,
        MerchantTransactionChannel channel,
        TransactionStatus status,
        RefusalCode refusalCode,
        long amountMinor,
        String currency,
        String cardholderName
) {}
