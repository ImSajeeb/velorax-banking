package com.velorax.account.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request payload for opening a new savings or current bank account.
 */
public record CreateAccountRequest(
        Long customerId,
        @NotBlank @Size(max = 30) String accountTypeCode,
        @Pattern(regexp = "^[A-Z]{3}$", message = "Currency must be a 3-letter ISO code") String currency
) {
}
