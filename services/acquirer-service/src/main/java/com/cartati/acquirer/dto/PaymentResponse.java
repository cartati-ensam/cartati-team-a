package com.cartati.acquirer.dto;

import com.cartati.acquirer.domain.Payment;
import com.cartati.common.status.RefusalCode;
import com.cartati.common.status.TransactionStatus;
import java.time.Instant;
import java.util.UUID;

public record PaymentResponse(
        UUID transactionId,
        TransactionStatus status,
        RefusalCode refusalCode,
        Long amountMinor,
        String currency,
        String maskedPan,
        Instant respondedAt
) {
    public static PaymentResponse from(Payment payment, String currency) {
        return new PaymentResponse(
                payment.getTransactionId(),
                payment.getStatus(),
                payment.getRefusalCode(),
                payment.getAmountCents(),
                currency,
                payment.getPanMasked(),
                payment.getUpdatedAt()
        );
    }
}
