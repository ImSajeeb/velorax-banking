package com.velorax.account.dto;

import jakarta.validation.constraints.Size;

/**
 * Optional reason payload supplied when an administrator soft-deletes a bank account.
 */
public record DeleteAccountRequest(
        @Size(max = 255) String reason
) {
}
