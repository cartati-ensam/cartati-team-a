package com.cartati.acquirer.merchant.web;

import com.cartati.acquirer.merchant.dto.MerchantTransactionDetail;
import com.cartati.acquirer.merchant.dto.MerchantTransactionPage;
import com.cartati.acquirer.merchant.dto.TransactionQuery;
import com.cartati.acquirer.merchant.service.MerchantReportingService;
import com.cartati.acquirer.merchant.service.MerchantTransactionService;
import com.cartati.common.status.TransactionStatus;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

/** MER-02 list and MER-03 detail, fed by transaction.status.changed. */
@RestController
@RequestMapping("/api/merchants/{merchantId}/transactions")
public class MerchantTransactionController {

    private final MerchantTransactionService service;
    private final MerchantReportingService reporting;

    public MerchantTransactionController(MerchantTransactionService service,
                                         MerchantReportingService reporting) {
        this.service = service;
        this.reporting = reporting;
    }

    @GetMapping
    public MerchantTransactionPage list(
            @PathVariable UUID merchantId,
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @RequestParam(required = false) TransactionStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) Long minMinor,
            @RequestParam(required = false) Long maxMinor,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size) {
        return service.list(userId, merchantId,
                new TransactionQuery(status, q, from, to, minMinor, maxMinor, page, size));
    }

    /** MER-03: one transaction with its timeline and decided refunds. */
    @GetMapping("/{transactionId}")
    public MerchantTransactionDetail detail(
            @PathVariable UUID merchantId,
            @PathVariable UUID transactionId,
            @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        return reporting.transactionDetail(userId, merchantId, transactionId);
    }
}
