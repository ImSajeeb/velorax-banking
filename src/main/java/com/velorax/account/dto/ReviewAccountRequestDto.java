package com.velorax.account.dto;

import jakarta.validation.constraints.Size;

public record ReviewAccountRequestDto(
        @Size(max = 255) String reviewNote
) {
}
