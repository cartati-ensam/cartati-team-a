package com.cartati.acquirer.merchant.dto;

/** One bar of the MER-06 seven-day revenue chart. */
public record DailyAmount(
        String day,
        String date,
        long amountMinor
) {}
