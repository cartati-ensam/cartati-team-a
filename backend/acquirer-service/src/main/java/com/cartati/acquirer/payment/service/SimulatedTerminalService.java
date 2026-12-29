package com.cartati.acquirer.payment.service;

import com.cartati.acquirer.payment.dto.SimulatedPaymentRequest;
import com.cartati.acquirer.payment.dto.SimulatedPaymentResponse;
import com.cartati.acquirer.payment.util.CardExpiry;
import com.cartati.acquirer.payment.util.PanMasker;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class SimulatedTerminalService {

    private static final DateTimeFormatter EXPIRY_FMT = DateTimeFormatter.ofPattern("MM/yy");
    private final Clock clock;

    public SimulatedTerminalService() {
        this(Clock.systemUTC());
    }

    public SimulatedTerminalService(Clock clock) {
        this.clock = clock;
    }

    public SimulatedPaymentResponse submit(SimulatedPaymentRequest request) {
        validateExpiryNotExpired(CardExpiry.normalize(request.expiry(), clock));
        validateLuhn(request.pan());

        // Never log PAN/CVV/OTP. Only masked PAN is carried forward.
        String maskedPan = PanMasker.mask(request.pan());
        return new SimulatedPaymentResponse(
                UUID.randomUUID(),
                maskedPan,
                request.amountMinor(),
                request.currency(),
                request.merchantId(),
                "RECEIVED",
                Instant.now(clock)
        );
    }

    private void validateExpiryNotExpired(String expiry) {
        final YearMonth cardExpiry;
        try {
            cardExpiry = YearMonth.parse(expiry, EXPIRY_FMT);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Expiry must be in MM/YY format");
        }
        YearMonth now = YearMonth.now(clock);
        if (cardExpiry.isBefore(now)) {
            throw new IllegalArgumentException("Card is expired");
        }
    }

    private void validateLuhn(String pan) {
        String digits = pan.replaceAll("\\s+", "");
        int sum = 0;
        boolean doubleDigit = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            char c = digits.charAt(i);
            if (c < '0' || c > '9') {
                throw new IllegalArgumentException("PAN must contain only digits");
            }
            int d = c - '0';
            if (doubleDigit) {
                d *= 2;
                if (d > 9) {
                    d -= 9;
                }
            }
            sum += d;
            doubleDigit = !doubleDigit;
        }
        if (sum % 10 != 0) {
            throw new IllegalArgumentException("PAN fails Luhn check");
        }
    }
}
