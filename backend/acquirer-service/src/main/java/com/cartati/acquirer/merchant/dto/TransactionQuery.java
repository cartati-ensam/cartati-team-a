package com.cartati.acquirer.merchant.dto;

import com.cartati.common.status.TransactionStatus;

import java.time.Instant;

/** Query parameters of MER-02; all filters are optional, paging is not. */
public record TransactionQuery(
        TransactionStatus status,
        String q,
        Instant from,
        Instant to,
        Long minMinor,
        Long maxMinor,
        int page,
        int size
) {}
