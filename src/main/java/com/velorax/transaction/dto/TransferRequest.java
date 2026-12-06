package com.velorax.transaction.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record TransferRequest(
        @NotBlank @Size(max = 20) String fromAccount,
        @NotBlank @Size(max = 20) String toAccount,
        @NotNull @DecimalMin(value = "0.01", message = "Transfer amount must be at least 0.01")
        @Digits(integer = 15, fraction = 4) BigDecimal amount,
        @Pattern(regexp = "^[A-Z]{3}$", message = "Currency must be a 3-letter ISO code") String currency,
        @Size(max = 255) String description
) {
}
