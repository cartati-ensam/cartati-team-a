package com.cartati.acquirer.payment.dto;

import com.cartati.acquirer.payment.util.CardExpiry;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

public record CreatePaymentRequest(
        @NotBlank String idempotencyKey,
        UUID transactionId,
        @NotNull UUID merchantId,
        UUID terminalId,
        @NotNull @Min(1) Long amountMinor,
        @NotBlank @Pattern(regexp = "^[A-Z]{3}$") String currency,
        @NotBlank @Pattern(regexp = "^[0-9]{13,19}$") String pan,
        @NotBlank
        @Pattern(regexp = CardExpiry.ACCEPTED_REGEX, message = CardExpiry.FORMAT_MESSAGE)
        String expiry,
        @Pattern(regexp = "^[0-9]{3}$") String cvv,
        @Pattern(regexp = "^[0-9]{6}$") String otp,
        String channel,
        @Pattern(regexp = "^[A-Z]{2}$") String merchantCountry
) {
    /** No PAN, no CVV, no OTP: safe for logs and exception messages. */
    @Override
    public String toString() {
        return "CreatePaymentRequest[idempotencyKey=" + idempotencyKey
                + ", transactionId=" + transactionId
                + ", merchantId=" + merchantId
                + ", terminalId=" + terminalId
                + ", amountMinor=" + amountMinor
                + ", currency=" + currency
                + ", channel=" + channel
                + ", merchantCountry=" + merchantCountry + "]";
    }
}
