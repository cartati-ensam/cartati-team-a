package com.cartati.acquirer.merchant.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record TerminalAttachRequest(
        @NotNull UUID merchantId
) {}
