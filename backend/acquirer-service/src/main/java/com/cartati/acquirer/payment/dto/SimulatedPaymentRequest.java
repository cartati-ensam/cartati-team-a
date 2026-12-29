package com.cartati.acquirer.payment.dto;

import com.cartati.acquirer.payment.util.CardExpiry;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record SimulatedPaymentRequest(
        @NotBlank
        @Pattern(regexp = "^[0-9]{13,19}$", message = "PAN must contain 13 to 19 digits")
        @Schema(description = "Full card number (13-19 digits). Never logged; masked in responses.", example = "4970100000001236", accessMode = Schema.AccessMode.WRITE_ONLY)
        String pan,

        @NotBlank
        @Pattern(regexp = CardExpiry.ACCEPTED_REGEX, message = CardExpiry.FORMAT_MESSAGE)
        @Schema(description = "Card expiry MM/YY, or virtual-card validity dd/MM HH:mm as shown by Team C.",
                example = "12/28")
        String expiry,

        @NotBlank
        @Pattern(regexp = "^[0-9]{3}$", message = "CVV must contain exactly 3 digits")
        @Schema(description = "Card CVV. Never logged or stored.", example = "123", accessMode = Schema.AccessMode.WRITE_ONLY)
        String cvv,

        @NotNull
        @Min(1)
        @Schema(description = "Amount in minor units (cents).", example = "1250")
        Long amountMinor,

        @NotBlank
        @Pattern(regexp = "^[A-Z]{3}$", message = "Currency must be a 3-letter ISO 4217 code")
        @Schema(example = "MAD")
        String currency,

        @Schema(description = "Optional merchant identifier for the simulated payment.", example = "MERCHANT-001")
        String merchantId
) {
    /** No PAN, no CVV: safe for logs and exception messages. */
    @Override
    public String toString() {
        return "SimulatedPaymentRequest[amountMinor=" + amountMinor
                + ", currency=" + currency
                + ", merchantId=" + merchantId + "]";
    }
}
