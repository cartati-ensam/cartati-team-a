package com.cartati.acquirer.payment.dto;

import com.cartati.acquirer.payment.domain.Payment;
import com.cartati.common.status.RefusalCode;
import com.cartati.common.status.TransactionStatus;
import java.time.Instant;
import java.util.UUID;

public record PaymentResponse(
        UUID transactionId,
        TransactionStatus status,
        RefusalCode refusalCode,
        String authorizationCode,
        Long amountMinor,
        String currency,
        String maskedPan,
        Instant respondedAt
) {
    public static PaymentResponse from(Payment payment, String currency) {
        return from(payment, currency, payment.getAuthorizationCode());
    }

    public static PaymentResponse from(Payment payment, String currency, String authorizationCode) {
        return new PaymentResponse(
                payment.getTransactionId(),
                payment.getStatus(),
                payment.getRefusalCode(),
                authorizationCode,
                payment.getAmountCents(),
                currency,
                payment.getPanMasked(),
                payment.getUpdatedAt()
        );
    }
}
