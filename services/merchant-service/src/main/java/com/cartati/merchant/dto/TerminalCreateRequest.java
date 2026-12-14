package com.cartati.merchant.dto;

import com.cartati.merchant.domain.TerminalStatus;
import com.cartati.merchant.domain.TerminalType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record TerminalCreateRequest(
        @NotBlank @Size(max = 120) String label,
        @NotNull TerminalType type,
        TerminalStatus status
) {}
