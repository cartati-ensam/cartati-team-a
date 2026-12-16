package com.cartati.acquirer.payment.client;

import java.util.UUID;

/**
 * Request body matching acquirer-switch.yaml (AuthorizationRequest).
 * PAN, CVV and OTP must never be logged.
 */
public record SwitchAuthorizationRequest(
        UUID transactionId,
        Long amountMinor,
        String currency,
        String pan,
        String expiry,
        String cvv,
        String otp,
        String channel,
        String merchantId,
        String merchantCountry,
        String requestedAt
) {
}
