package com.cartati.acquirer.merchant.service;

import com.cartati.acquirer.merchant.domain.Merchant;
import com.cartati.acquirer.merchant.domain.Terminal;
import com.cartati.acquirer.merchant.domain.TerminalStatus;
import com.cartati.acquirer.merchant.dto.TerminalAttachRequest;
import com.cartati.acquirer.merchant.dto.TerminalCreateRequest;
import com.cartati.acquirer.merchant.dto.TerminalResponse;
import com.cartati.acquirer.merchant.dto.TerminalUpdateRequest;
import com.cartati.acquirer.merchant.exception.NotFoundException;
import com.cartati.acquirer.merchant.mapper.TerminalMapper;
import com.cartati.acquirer.merchant.repository.TerminalRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class TerminalService {

    private final TerminalRepository terminalRepository;
    private final MerchantService merchantService;
    private final TerminalMapper terminalMapper;

    public TerminalService(TerminalRepository terminalRepository, MerchantService merchantService, TerminalMapper terminalMapper) {
        this.terminalRepository = terminalRepository;
        this.merchantService = merchantService;
        this.terminalMapper = terminalMapper;
    }

    @Transactional
    public TerminalResponse create(UUID merchantId, TerminalCreateRequest request) {
        Merchant merchant = merchantService.findMerchant(merchantId);
        Terminal terminal = new Terminal();
        terminal.setMerchant(merchant);
        terminal.setLabel(request.label());
        terminal.setType(request.type());
        terminal.setStatus(request.status() != null ? request.status() : TerminalStatus.ACTIVE);
        return terminalMapper.toResponse(terminalRepository.save(terminal));
    }

    @Transactional(readOnly = true)
    public List<TerminalResponse> listByMerchant(UUID merchantId) {
        merchantService.findMerchant(merchantId);
        return terminalRepository.findByMerchantId(merchantId).stream().map(terminalMapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public TerminalResponse get(UUID terminalId) {
        return terminalMapper.toResponse(findTerminal(terminalId));
    }

    @Transactional
    public TerminalResponse update(UUID terminalId, TerminalUpdateRequest request) {
        Terminal terminal = findTerminal(terminalId);
        terminal.setLabel(request.label());
        terminal.setType(request.type());
        terminal.setStatus(request.status());
        return terminalMapper.toResponse(terminalRepository.save(terminal));
    }

    @Transactional
    public TerminalResponse attach(UUID terminalId, TerminalAttachRequest request) {
        Terminal terminal = findTerminal(terminalId);
        Merchant merchant = merchantService.findMerchant(request.merchantId());
        terminal.setMerchant(merchant);
        return terminalMapper.toResponse(terminalRepository.save(terminal));
    }

    @Transactional
    public void delete(UUID terminalId) {
        Terminal terminal = findTerminal(terminalId);
        terminalRepository.delete(terminal);
    }

    @Transactional(readOnly = true)
    public Terminal findTerminal(UUID terminalId) {
        return terminalRepository.findById(terminalId)
                .orElseThrow(() -> new NotFoundException("Terminal not found: " + terminalId));
    }
}
