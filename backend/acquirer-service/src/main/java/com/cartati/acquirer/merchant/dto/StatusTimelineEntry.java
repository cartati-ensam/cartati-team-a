package com.cartati.acquirer.merchant.dto;

import com.cartati.common.status.TransactionStatus;

import java.time.Instant;

/** One MER-03 timeline entry: a status change or a successful refund. */
public record StatusTimelineEntry(
        TransactionStatus status,
        Instant at,
        String detail
) {}
