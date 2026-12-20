package com.cartati.acquirer.payment.exception;

public class PaymentUnauthenticatedException extends RuntimeException {

    public PaymentUnauthenticatedException(String message) {
        super(message);
    }
}
