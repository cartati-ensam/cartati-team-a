package com.cartati.acquirer.merchant.dto;

import com.cartati.common.status.TransactionStatus;

import java.time.Instant;

/**
 * MER-05 line. `at` is the contract field; `time` is the same instant under the
 * name the existing merchant-web model reads, so both clients work.
 */
public record StatementLine(
        Instant at,
        Instant time,
        String reference,
        String type,
        String maskedPan,
        TransactionStatus status,
        long signedMinor,
        long amountMinor
) {}
