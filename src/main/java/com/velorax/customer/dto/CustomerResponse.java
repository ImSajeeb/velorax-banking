package com.velorax.customer.dto;

import com.velorax.customer.entity.Customer;
import com.velorax.customer.entity.CustomerStatus;

import java.time.Instant;
import java.time.LocalDate;

public record CustomerResponse(
        Long id,
        String customerCode,
        String firstName,
        String lastName,
        String email,
        String phone,
        String nationalId,
        LocalDate dateOfBirth,
        String address,
        CustomerStatus status,
        String suspensionReason,
        Instant suspendedAt,
        Instant createdAt
) {
    public static CustomerResponse from(Customer c) {
        return new CustomerResponse(
                c.getId(),
                c.getCustomerCode(),
                c.getFirstName(),
                c.getLastName(),
                c.getEmail(),
                c.getPhone(),
                c.getNationalId(),
                c.getDateOfBirth(),
                c.getAddress(),
                c.getStatus(),
                c.getSuspensionReason(),
                c.getSuspendedAt(),
                c.getCreatedAt()
        );
    }
}
