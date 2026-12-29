package com.cartati.acquirer.payment.util;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Card expiry accepted by the acquirer.
 *
 * <p>The usual physical card expiry is {@code MM/YY}. Team C's cardholder app shows a virtual
 * card's validity as {@code dd/MM HH:mm} (local date and time of {@code validUntil}). The terminal
 * and this service accept both; the switch, issuer and card-service still receive {@code MM/YY}.
 * A virtual card lives at most 24 h, so the year of a {@code dd/MM HH:mm} value is the one
 * (previous, current or next) closest to now.
 */
public final class CardExpiry {

    public static final String MM_YY_REGEX = "^(0[1-9]|1[0-2])/[0-9]{2}$";
    public static final String DD_MM_HH_MM_REGEX =
            "^(0[1-9]|[12][0-9]|3[01])/(0[1-9]|1[0-2]) (?:[01][0-9]|2[0-3]):[0-5][0-9]$";
    /** Bean-validation pattern: either card expiry format. */
    public static final String ACCEPTED_REGEX = "^(?:(?:0[1-9]|1[0-2])/[0-9]{2}"
            + "|(?:0[1-9]|[12][0-9]|3[01])/(?:0[1-9]|1[0-2]) (?:[01][0-9]|2[0-3]):[0-5][0-9])$";
    public static final String FORMAT_MESSAGE = "Expiry must be in MM/YY or dd/MM HH:mm format";

    private static final Pattern MM_YY = Pattern.compile(MM_YY_REGEX);
    private static final Pattern DD_MM_HH_MM = Pattern.compile("^([0-9]{2})/([0-9]{2}) ([0-9]{2}):([0-9]{2})$");

    private CardExpiry() {
    }

    /** Normalizes to {@code MM/YY} using the system UTC clock. */
    public static String normalize(String expiry) {
        return normalize(expiry, Clock.systemUTC());
    }

    /**
     * Normalizes {@code MM/YY} or {@code dd/MM HH:mm} to {@code MM/YY}.
     *
     * @throws IllegalArgumentException when the format or the calendar date is invalid
     */
    public static String normalize(String expiry, Clock clock) {
        if (expiry == null) {
            throw new IllegalArgumentException(FORMAT_MESSAGE);
        }
        if (MM_YY.matcher(expiry).matches()) {
            return expiry;
        }
        Matcher validity = DD_MM_HH_MM.matcher(expiry);
        if (!validity.matches()) {
            throw new IllegalArgumentException(FORMAT_MESSAGE);
        }

        int day = Integer.parseInt(validity.group(1));
        int month = Integer.parseInt(validity.group(2));
        int hour = Integer.parseInt(validity.group(3));
        int minute = Integer.parseInt(validity.group(4));
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime best = null;
        long bestDistance = Long.MAX_VALUE;
        for (int year = now.getYear() - 1; year <= now.getYear() + 1; year++) {
            LocalDateTime candidate;
            try {
                candidate = LocalDateTime.of(year, month, day, hour, minute);
            } catch (java.time.DateTimeException ex) {
                continue;
            }
            long distance = Math.abs(Duration.between(now, candidate).getSeconds());
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        if (best == null) {
            throw new IllegalArgumentException("Expiry is not a valid date");
        }
        return String.format("%02d/%02d", best.getMonthValue(), best.getYear() % 100);
    }
}
