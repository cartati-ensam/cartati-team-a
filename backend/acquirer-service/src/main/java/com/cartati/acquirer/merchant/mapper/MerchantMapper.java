package com.cartati.acquirer.merchant.mapper;

import com.cartati.acquirer.merchant.domain.Merchant;
import com.cartati.acquirer.merchant.dto.MerchantResponse;
import org.springframework.stereotype.Component;

@Component
public class MerchantMapper {

    public MerchantResponse toResponse(Merchant merchant) {
        return new MerchantResponse(
                merchant.getId(),
                merchant.getName(),
                merchant.getLegalId(),
                merchant.getStatus(),
                merchant.getOwnerUserId(),
                merchant.getCreatedAt()
        );
    }
}
