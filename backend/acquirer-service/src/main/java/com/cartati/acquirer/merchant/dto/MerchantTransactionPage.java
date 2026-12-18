package com.cartati.acquirer.merchant.dto;

import java.util.List;

/** Minimal Spring-style page: the frontend reads `number`, not `pageable`. */
public record MerchantTransactionPage(
        List<MerchantTransactionResponse> content,
        int number,
        int size,
        long totalElements,
        int totalPages
) {}
