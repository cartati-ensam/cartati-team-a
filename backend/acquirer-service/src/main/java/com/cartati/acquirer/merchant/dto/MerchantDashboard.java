package com.cartati.acquirer.merchant.dto;

import java.util.List;

/**
 * MER-06: everything the dashboard shows in one call.
 * `acceptanceRatePct` is a number (one decimal) because the existing
 * merchant-web dashboard formats it with `toFixed`.
 */
public record MerchantDashboard(
        long revenueTodayMinor,
        int revenueTrendPct,
        int transactionsToday,
        int pendingToday,
        double acceptanceRatePct,
        long refundsTodayMinor,
        int refundsTodayCount,
        int activeTerminals,
        List<DailyAmount> last7Days,
        List<StatusCount> statusMix,
        List<MerchantTransactionResponse> latest
) {}
