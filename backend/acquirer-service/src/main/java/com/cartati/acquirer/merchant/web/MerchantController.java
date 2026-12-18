package com.cartati.acquirer.merchant.web;

import com.cartati.acquirer.merchant.dto.MerchantCreateRequest;
import com.cartati.acquirer.merchant.dto.MerchantResponse;
import com.cartati.acquirer.merchant.dto.MerchantUpdateRequest;
import com.cartati.acquirer.merchant.service.MerchantService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/merchants")
public class MerchantController {

    private final MerchantService merchantService;

    public MerchantController(MerchantService merchantService) {
        this.merchantService = merchantService;
    }

    @PostMapping
    public ResponseEntity<MerchantResponse> create(@Valid @RequestBody MerchantCreateRequest request) {
        MerchantResponse response = merchantService.create(request);
        return ResponseEntity.created(URI.create("/api/merchants/" + response.id())).body(response);
    }

    @GetMapping
    public List<MerchantResponse> list() {
        return merchantService.list();
    }

    /** MER-01: X-User-Id is rewritten by the gateway from the JWT, never trusted from the client. */
    @GetMapping("/me")
    public MerchantResponse me(@RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        return merchantService.me(userId);
    }

    @GetMapping("/{merchantId}")
    public MerchantResponse get(@PathVariable UUID merchantId) {
        return merchantService.get(merchantId);
    }

    @PutMapping("/{merchantId}")
    public MerchantResponse update(@PathVariable UUID merchantId, @Valid @RequestBody MerchantUpdateRequest request) {
        return merchantService.update(merchantId, request);
    }

    @DeleteMapping("/{merchantId}")
    public ResponseEntity<Void> delete(@PathVariable UUID merchantId) {
        merchantService.delete(merchantId);
        return ResponseEntity.noContent().build();
    }
}
