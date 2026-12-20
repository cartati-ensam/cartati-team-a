package com.cartati.acquirer.merchant.web;

import com.cartati.acquirer.merchant.dto.DailyStatement;
import com.cartati.acquirer.merchant.dto.MerchantDashboard;
import com.cartati.acquirer.merchant.service.MerchantReportingService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** MER-05 daily statement and MER-06 dashboard (acquirer-service · merchant). */
@RestController
@RequestMapping("/api/merchants/{merchantId}")
public class MerchantStatementController {

    private final MerchantReportingService service;

    public MerchantStatementController(MerchantReportingService service) {
        this.service = service;
    }

    @GetMapping("/statements")
    public DailyStatement statement(
            @PathVariable UUID merchantId,
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @RequestParam(name = "date", required = false) String date) {
        return service.dailyStatement(userId, merchantId, date);
    }

    @GetMapping("/dashboard")
    public MerchantDashboard dashboard(
            @PathVariable UUID merchantId,
            @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        return service.dashboard(userId, merchantId);
    }
}
