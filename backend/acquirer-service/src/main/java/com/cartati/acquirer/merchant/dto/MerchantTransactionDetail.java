package com.cartati.acquirer.merchant.dto;

import com.cartati.acquirer.merchant.domain.MerchantTransactionChannel;
import com.cartati.common.status.RefusalCode;
import com.cartati.common.status.TransactionStatus;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** MER-03: a MER-02 row plus captured/refunded amounts, timeline and refunds. */
public record MerchantTransactionDetail(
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
        String cardholderName,
        String authorizationCode,
        long capturedMinor,
        long refundedMinor,
        List<StatusTimelineEntry> timeline,
        List<MerchantRefundDetail> refunds,
        @JsonInclude(JsonInclude.Include.NON_NULL) MerchantPendingRefund pendingRefund
) {}
