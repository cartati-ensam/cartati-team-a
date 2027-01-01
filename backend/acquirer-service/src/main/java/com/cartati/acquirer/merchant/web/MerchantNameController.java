package com.cartati.acquirer.merchant.web;

import com.cartati.acquirer.merchant.dto.MerchantNameResponse;
import com.cartati.acquirer.merchant.service.MerchantService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * The shop name a cardholder reads next to a payment: the bank only receives the merchantId.
 * Not under /api/merchants/**, which the gateway keeps for MERCHANT and ADMIN: any logged-in user may read a name.
 */
@RestController
public class MerchantNameController {

    private final MerchantService merchantService;

    public MerchantNameController(MerchantService merchantService) {
        this.merchantService = merchantService;
    }

    @GetMapping("/api/acquirer/merchants/{merchantId}/name")
    public MerchantNameResponse name(@PathVariable UUID merchantId) {
        return merchantService.name(merchantId);
    }
}
