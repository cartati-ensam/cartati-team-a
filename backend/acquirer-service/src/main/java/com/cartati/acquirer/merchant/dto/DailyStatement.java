package com.cartati.acquirer.merchant.dto;

import java.util.List;

/** MER-05: one local day, totals and every operation. Amounts are MAD cents. */
public record DailyStatement(
        String date,
        long capturedMinor,
        int capturedCount,
        long refundedMinor,
        int refundedCount,
        long netMinor,
        List<StatementLine> lines
) {}
