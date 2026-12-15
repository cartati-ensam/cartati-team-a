package com.cartati.acquirer.exception;

import java.util.UUID;

public class PaymentNotFoundException extends RuntimeException {

    public PaymentNotFoundException(UUID transactionId) {
        super("Payment not found: " + transactionId);
    }
}
