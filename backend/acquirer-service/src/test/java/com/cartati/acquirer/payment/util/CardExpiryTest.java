package com.cartati.acquirer.payment.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class CardExpiryTest {

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-29T12:00:00Z"), ZoneOffset.UTC);

    @Test
    void normalize_keepsPhysicalCardExpiryMmYy() {
        assertThat(CardExpiry.normalize("12/29", clock)).isEqualTo("12/29");
        assertThat(CardExpiry.normalize("01/27", clock)).isEqualTo("01/27");
    }

    @Test
    void normalize_convertsTeamCVirtualCardValidityToMmYy() {
        // dd/MM HH:mm has no year: the closest of previous/current/next year is chosen (24 h max validity).
        assertThat(CardExpiry.normalize("30/12 03:45", clock)).isEqualTo("12/26");
        assertThat(CardExpiry.normalize("01/01 03:45", clock)).isEqualTo("01/27");
        assertThat(CardExpiry.normalize("29/12 23:59", clock)).isEqualTo("12/26");
        assertThat(CardExpiry.normalize("28/02 10:00", clock)).isEqualTo("02/27");
    }

    @Test
    void normalize_rejectsImpossibleCalendarDates() {
        assertThatThrownBy(() -> CardExpiry.normalize("30/02 03:45", clock))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Expiry is not a valid date");
        assertThatThrownBy(() -> CardExpiry.normalize("31/04 03:45", clock))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Expiry is not a valid date");
        assertThatThrownBy(() -> CardExpiry.normalize("29/02 10:00", clock))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Expiry is not a valid date");
    }

    @Test
    void normalize_rejectsUnknownFormats() {
        assertThatThrownBy(() -> CardExpiry.normalize("12/2", clock))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(CardExpiry.FORMAT_MESSAGE);
        assertThatThrownBy(() -> CardExpiry.normalize("13/29", clock))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(CardExpiry.FORMAT_MESSAGE);
        assertThatThrownBy(() -> CardExpiry.normalize("2612", clock))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(CardExpiry.FORMAT_MESSAGE);
        assertThatThrownBy(() -> CardExpiry.normalize(null, clock))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(CardExpiry.FORMAT_MESSAGE);
    }
}
