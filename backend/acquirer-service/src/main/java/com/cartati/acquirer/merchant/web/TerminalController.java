package com.cartati.acquirer.merchant.web;

import com.cartati.acquirer.merchant.dto.TerminalAttachRequest;
import com.cartati.acquirer.merchant.dto.TerminalCreateRequest;
import com.cartati.acquirer.merchant.dto.TerminalResponse;
import com.cartati.acquirer.merchant.dto.TerminalUpdateRequest;
import com.cartati.acquirer.merchant.service.TerminalService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class TerminalController {

    private final TerminalService terminalService;

    public TerminalController(TerminalService terminalService) {
        this.terminalService = terminalService;
    }

    @PostMapping("/merchants/{merchantId}/terminals")
    public ResponseEntity<TerminalResponse> create(@PathVariable UUID merchantId,
                                                   @Valid @RequestBody TerminalCreateRequest request) {
        TerminalResponse response = terminalService.create(merchantId, request);
        return ResponseEntity.created(URI.create("/api/terminals/" + response.id())).body(response);
    }

    @GetMapping("/merchants/{merchantId}/terminals")
    public List<TerminalResponse> listByMerchant(@PathVariable UUID merchantId) {
        return terminalService.listByMerchant(merchantId);
    }

    @GetMapping("/terminals/{terminalId}")
    public TerminalResponse get(@PathVariable UUID terminalId) {
        return terminalService.get(terminalId);
    }

    @PutMapping("/terminals/{terminalId}")
    public TerminalResponse update(@PathVariable UUID terminalId, @Valid @RequestBody TerminalUpdateRequest request) {
        return terminalService.update(terminalId, request);
    }

    @PutMapping("/terminals/{terminalId}/merchant")
    public TerminalResponse attach(@PathVariable UUID terminalId, @Valid @RequestBody TerminalAttachRequest request) {
        return terminalService.attach(terminalId, request);
    }

    @DeleteMapping("/terminals/{terminalId}")
    public ResponseEntity<Void> delete(@PathVariable UUID terminalId) {
        terminalService.delete(terminalId);
        return ResponseEntity.noContent().build();
    }
}
