package com.cartati.acquirer.payment.util;

public final class PanMasker {

    private PanMasker() {
    }

    /**
     * Masks a PAN as BIN (first 6) + stars + last 4. Never returns the full PAN.
     * For 13-15 digit PANs this still produces at least 6 stars to avoid leaking digits.
     */
    public static String mask(String pan) {
        if (pan == null) {
            return null;
        }
        String digits = pan.replaceAll("\\s+", "");
        if (digits.length() < 13 || digits.length() > 19 || !digits.matches("\\d+")) {
            return "******";
        }
        int maskLen = Math.max(6, digits.length() - 10);
        return digits.substring(0, 6) + "*".repeat(maskLen) + digits.substring(digits.length() - 4);
    }
}
