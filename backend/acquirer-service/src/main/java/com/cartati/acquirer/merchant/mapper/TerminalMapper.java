package com.cartati.acquirer.merchant.mapper;

import com.cartati.acquirer.merchant.domain.Terminal;
import com.cartati.acquirer.merchant.dto.TerminalResponse;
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
