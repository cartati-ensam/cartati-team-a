package com.cartati.acquirer.merchant.web;

import com.cartati.acquirer.merchant.dto.MerchantRefundRequest;
import com.cartati.acquirer.merchant.dto.MerchantRefundResponse;
import com.cartati.acquirer.merchant.service.MerchantRefundService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** MER-04: total or partial refund. Merchant module is the only owner of refunds. */
@RestController
@RequestMapping("/api/merchants/transactions")
public class MerchantRefundController {

    private final MerchantRefundService service;

    public MerchantRefundController(MerchantRefundService service) {
        this.service = service;
    }

    @PostMapping("/{transactionId}/refund")
    public MerchantRefundResponse refund(
            @PathVariable UUID transactionId,
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @Valid @RequestBody MerchantRefundRequest request) {
        return service.refund(userId, transactionId, request);
    }
}
