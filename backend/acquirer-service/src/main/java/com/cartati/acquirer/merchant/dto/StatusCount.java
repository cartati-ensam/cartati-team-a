package com.cartati.acquirer.merchant.dto;

import com.cartati.common.status.TransactionStatus;

/** One slice of the MER-06 status mix. */
public record StatusCount(
        TransactionStatus status,
        long count
) {}
