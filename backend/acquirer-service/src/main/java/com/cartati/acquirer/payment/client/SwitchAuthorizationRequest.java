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
    /** No PAN, no CVV, no OTP: safe for logs and exception messages. */
    @Override
    public String toString() {
        return "SwitchAuthorizationRequest[transactionId=" + transactionId
                + ", amountMinor=" + amountMinor
                + ", currency=" + currency
                + ", channel=" + channel
                + ", merchantId=" + merchantId
                + ", merchantCountry=" + merchantCountry
                + ", requestedAt=" + requestedAt + "]";
    }
}
