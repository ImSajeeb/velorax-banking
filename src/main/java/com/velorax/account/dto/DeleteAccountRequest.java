package com.velorax.account.dto;

import jakarta.validation.constraints.Size;

public record DeleteAccountRequest(
        @Size(max = 255) String reason
) {
}
