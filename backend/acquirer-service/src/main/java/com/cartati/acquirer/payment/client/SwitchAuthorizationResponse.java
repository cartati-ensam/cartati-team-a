package com.cartati.acquirer.payment.client;

import com.cartati.common.status.RefusalCode;
import com.cartati.common.status.TransactionStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * Response body matching acquirer-switch.yaml (AuthorizationResponse).
 */
public record SwitchAuthorizationResponse(
        UUID transactionId,
        TransactionStatus status,
        RefusalCode refusalCode,
        String authorizationCode,
        String maskedPan,
        Instant respondedAt
) {
}
