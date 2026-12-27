package com.cartati.acquirer.payment.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class CreatePaymentRequestTest {

    @Test
    void toString_excludesPanCvvAndOtp() {
        UUID txId = UUID.randomUUID();
        UUID merchantId = UUID.randomUUID();
        CreatePaymentRequest request = new CreatePaymentRequest(
                "idem-163",
                txId,
                merchantId,
                null,
                15000L,
                "MAD",
                "4970123456789012",
                "12/28",
                "847",
                "654321",
                "ECOMMERCE",
                "MA");

        String text = request.toString();

        assertThat(text)
                .doesNotContain("4970123456789012")
                .doesNotContain("847")
                .doesNotContain("654321")
                .contains(txId.toString())
                .contains("15000")
                .contains("MAD");
    }
}
