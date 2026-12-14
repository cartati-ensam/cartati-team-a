package com.cartati.merchant.mapper;

import com.cartati.merchant.domain.Terminal;
import com.cartati.merchant.dto.TerminalResponse;
import org.springframework.stereotype.Component;

@Component
public class TerminalMapper {

    public TerminalResponse toResponse(Terminal terminal) {
        return new TerminalResponse(
                terminal.getId(),
                terminal.getMerchant().getId(),
                terminal.getLabel(),
                terminal.getType(),
                terminal.getStatus(),
                terminal.getCreatedAt()
        );
    }
}
