package com.cartati.acquirer.payment.client;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class SwitchAuthorizationRequestTest {

    @Test
    void toString_excludesPanCvvAndOtp() {
        UUID txId = UUID.randomUUID();
        SwitchAuthorizationRequest request = new SwitchAuthorizationRequest(
                txId,
                15000L,
                "MAD",
                "4970123456789012",
                "12/28",
                "847",
                "654321",
                "ECOMMERCE",
                "merchant-1",
                "MA",
                "2026-12-27T13:00:00Z");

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
