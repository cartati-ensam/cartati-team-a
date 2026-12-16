package com.cartati.acquirer.payment.web;

import com.cartati.acquirer.payment.dto.SimulatedPaymentRequest;
import com.cartati.acquirer.payment.dto.SimulatedPaymentResponse;
import com.cartati.acquirer.payment.service.SimulatedTerminalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/terminal/payments")
@Tag(name = "Simulated Terminal")
public class SimulatedTerminalController {

    private final SimulatedTerminalService service;

    public SimulatedTerminalController(SimulatedTerminalService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Submit a simulated card payment", description = "Validates card input format and accepts the simulated payment. PAN is masked in the response; PAN/CVV are never logged.")
    public SimulatedPaymentResponse submit(@Valid @RequestBody SimulatedPaymentRequest request) {
        return service.submit(request);
    }
}
