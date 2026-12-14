package com.cartati.merchant.mapper;

import com.cartati.merchant.domain.Merchant;
import com.cartati.merchant.dto.MerchantResponse;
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
