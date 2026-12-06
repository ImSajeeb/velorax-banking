package com.velorax.customer.dto;

import com.velorax.customer.entity.CustomerStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateCustomerStatusRequest(
        @NotNull CustomerStatus status,
        @Size(max = 255) String reason
) {
}
