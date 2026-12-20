package com.cartati.acquirer.payment.web;

import com.cartati.acquirer.payment.dto.CreatePaymentRequest;
import com.cartati.acquirer.payment.dto.PaymentResponse;
import com.cartati.acquirer.payment.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/acquirer/payments")
@Tag(name = "Acquirer Payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping
    @Operation(summary = "Create a payment transaction (generates transactionId UUID, initial status EN_ATTENTE)")
    public ResponseEntity<PaymentResponse> create(@Valid @RequestBody CreatePaymentRequest request) {
        PaymentResponse response = paymentService.createTransaction(request);
        return ResponseEntity
                .created(URI.create("/api/acquirer/payments/" + response.transactionId()))
                .body(response);
    }

    @GetMapping("/{transactionId}")
    @Operation(summary = "Get payment status by transactionId")
    public PaymentResponse getById(@PathVariable UUID transactionId) {
        return paymentService.getTransaction(transactionId);
    }

    @PostMapping("/{transactionId}/capture")
    @Operation(summary = "Capture an authorized payment (AUTORISEE -> CAPTUREE)")
    public ResponseEntity<PaymentResponse> capture(@PathVariable UUID transactionId) {
        return ResponseEntity.ok(paymentService.captureTransaction(transactionId));
    }

    @PostMapping("/{transactionId}/cancel")
    @Operation(summary = "Cancel a payment before capture (void -> ANNULEE)")
    public ResponseEntity<PaymentResponse> cancel(
            @PathVariable UUID transactionId,
            @RequestHeader(value = "X-User-Id", required = false) UUID userId) {
        return ResponseEntity.ok(paymentService.cancelTransaction(transactionId, userId));
    }
}
