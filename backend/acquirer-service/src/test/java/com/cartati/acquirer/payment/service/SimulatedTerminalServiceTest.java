package com.cartati.acquirer.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cartati.acquirer.payment.dto.SimulatedPaymentRequest;
import com.cartati.acquirer.payment.dto.SimulatedPaymentResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class SimulatedTerminalServiceTest {

    private final Clock clock = Clock.fixed(Instant.parse("2026-06-01T10:00:00Z"), ZoneOffset.UTC);
    private final SimulatedTerminalService service = new SimulatedTerminalService(clock);

    @Test
    void submit_validCard_returnsMaskedPanAndNoSensitiveData() {
        SimulatedPaymentRequest request = new SimulatedPaymentRequest(
                "4111111111111111", "12/28", "123", 1250L, "MAD", "MERCHANT-001");

        SimulatedPaymentResponse response = service.submit(request);

        assertThat(response.transactionId()).isNotNull();
        assertThat(response.maskedPan()).isEqualTo("411111******1111");
        assertThat(response.maskedPan()).doesNotContain("4111111111111111");
        assertThat(response.amountMinor()).isEqualTo(1250L);
        assertThat(response.currency()).isEqualTo("MAD");
        assertThat(response.merchantId()).isEqualTo("MERCHANT-001");
        assertThat(response.status()).isEqualTo("RECEIVED");
        assertThat(response.receivedAt()).isEqualTo(Instant.parse("2026-06-01T10:00:00Z"));
        // response carries no PAN/CVV fields by design (record has none)
        assertThat(response.toString()).doesNotContain("123");
        assertThat(response.toString()).doesNotContain("4111111111111111");
    }

    @Test
    void submit_expiredCard_isRejected() {
        SimulatedPaymentRequest request = new SimulatedPaymentRequest(
                "4111111111111111", "01/20", "123", 100L, "MAD", null);

        assertThatThrownBy(() -> service.submit(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("expired");
    }

    @Test
    void submit_teamCVirtualCardValidity_isAccepted() {
        SimulatedPaymentRequest request = new SimulatedPaymentRequest(
                "4111111111111111", "30/06 03:45", "123", 1250L, "MAD", "MERCHANT-001");

        SimulatedPaymentResponse response = service.submit(request);

        assertThat(response.status()).isEqualTo("RECEIVED");
        assertThat(response.maskedPan()).isEqualTo("411111******1111");
    }

    @Test
    void submit_expiredTeamCVirtualCardValidity_isRejected() {
        SimulatedPaymentRequest request = new SimulatedPaymentRequest(
                "4111111111111111", "01/05 03:45", "123", 100L, "MAD", null);

        assertThatThrownBy(() -> service.submit(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("expired");
    }

    @Test
    void submit_impossibleTeamCDate_isRejected() {
        SimulatedPaymentRequest request = new SimulatedPaymentRequest(
                "4111111111111111", "31/06 03:45", "123", 100L, "MAD", null);

        assertThatThrownBy(() -> service.submit(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Expiry is not a valid date");
    }

    @Test
    void submit_invalidLuhn_isRejected() {
        SimulatedPaymentRequest request = new SimulatedPaymentRequest(
                "4111111111111112", "12/28", "123", 100L, "MAD", null);

        assertThatThrownBy(() -> service.submit(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Luhn");
    }
}
