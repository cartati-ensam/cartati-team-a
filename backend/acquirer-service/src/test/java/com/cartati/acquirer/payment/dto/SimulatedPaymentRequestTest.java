package com.cartati.acquirer.payment.dto;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SimulatedPaymentRequestTest {

    @Test
    void toString_excludesPanAndCvv() {
        SimulatedPaymentRequest request = new SimulatedPaymentRequest(
                "4970123456789012",
                "12/28",
                "847",
                2500L,
                "MAD",
                "MERCHANT-001");

        String text = request.toString();

        assertThat(text)
                .doesNotContain("4970123456789012")
                .doesNotContain("847")
                .contains("2500")
                .contains("MAD")
                .contains("MERCHANT-001");
    }
}
