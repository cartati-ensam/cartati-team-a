package com.cartati.acquirer.merchant.dto;

import java.util.UUID;

/** The public part of a merchant: its name only, never its legalId nor its owner. */
public record MerchantNameResponse(UUID id, String name) {
}
