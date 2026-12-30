package com.cartati.acquirer.merchant.dto;

import java.util.UUID;

/** CFL-170: a refund without a certain answer from the bank, to send again with the same refundId and amount. */
public record MerchantPendingRefund(UUID refundId, long amountMinor) {}
