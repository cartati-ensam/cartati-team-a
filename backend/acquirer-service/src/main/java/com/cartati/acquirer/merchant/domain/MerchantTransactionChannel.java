package com.cartati.acquirer.merchant.domain;

/** Origin of a payment, derived from the event's terminalId (MER-02). */
public enum MerchantTransactionChannel {
    ECOMMERCE,
    TERMINAL,
    WALLET_QR
}
