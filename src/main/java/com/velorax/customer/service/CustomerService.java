package com.velorax.customer.service;

import com.velorax.audit.service.AuditService;
import com.velorax.common.exception.ConflictException;
import com.velorax.common.exception.ResourceNotFoundException;
import com.velorax.common.response.PagedResponse;
import com.velorax.customer.dto.CreateCustomerRequest;
import com.velorax.customer.dto.CustomerResponse;
import com.velorax.customer.dto.UpdateCustomerRequest;
import com.velorax.customer.dto.UpdateCustomerStatusRequest;
import com.velorax.customer.entity.Customer;
import com.velorax.customer.entity.CustomerStatus;
import com.velorax.customer.repository.CustomerRepository;
import com.velorax.security.SecurityUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

/**
 * Manages customer profiles, search, updates, and lifecycle status transitions.
 */
@Service
public class CustomerService {

    private final CustomerRepository customerRepository;
    private final AuditService auditService;

    public CustomerService(CustomerRepository customerRepository, AuditService auditService) {
        this.customerRepository = customerRepository;
        this.auditService = auditService;
    }

    @Transactional
    public CustomerResponse createCustomer(CreateCustomerRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        String normalizedPhone = request.phone().trim();
        String normalizedNationalId = request.nationalId().trim();

        if (customerRepository.existsByEmail(normalizedEmail)) {
            throw new ConflictException("EMAIL_EXISTS", "Email address is already registered");
        }
        if (customerRepository.existsByPhone(normalizedPhone)) {
            throw new ConflictException("PHONE_EXISTS", "Phone number is already registered");
        }
        if (customerRepository.existsByNationalId(normalizedNationalId)) {
            throw new ConflictException("NATIONAL_ID_EXISTS", "National ID is already registered");
        }

        String customerCode = "CUS-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        Customer customer = new Customer(
                null,
                customerCode,
                request.firstName().trim(),
                request.lastName().trim(),
                normalizedEmail,
                normalizedPhone,
                normalizedNationalId,
                request.dateOfBirth(),
                request.address() != null ? request.address().trim() : null
        );
        Customer saved = customerRepository.save(customer);

        auditService.record(
                SecurityUtils.currentUserId(),
                "CUSTOMER_CREATED",
                "Customer",
                String.valueOf(saved.getId()),
                Map.of("customerCode", saved.getCustomerCode(), "email", saved.getEmail())
        );

        return CustomerResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public CustomerResponse getCustomerById(Long id) {
        Customer customer = findEntityById(id);
        SecurityUtils.assertAdminOrOwner(customer.getUserId());
        return CustomerResponse.from(customer);
    }

    @Transactional(readOnly = true)
    public CustomerResponse getMyProfile() {
        Long userId = SecurityUtils.currentUserId();
        Customer customer = customerRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("No customer profile linked to the current user"));
        return CustomerResponse.from(customer);
    }

    @Transactional(readOnly = true)
    public PagedResponse<CustomerResponse> listCustomers(String query, CustomerStatus status, Pageable pageable) {
        Page<CustomerResponse> page = customerRepository.searchCustomers(query, status, pageable)
                .map(CustomerResponse::from);
        return PagedResponse.from(page);
    }

    @Transactional
    public CustomerResponse updateCustomer(Long id, UpdateCustomerRequest request) {
        Customer customer = findEntityById(id);
        SecurityUtils.assertAdminOrOwner(customer.getUserId());

        String normalizedEmail = request.email().trim().toLowerCase();
        String normalizedPhone = request.phone().trim();

        if (customerRepository.existsByEmailAndIdNot(normalizedEmail, id)) {
            throw new ConflictException("EMAIL_EXISTS", "Email address is already in use by another customer");
        }
        if (customerRepository.existsByPhoneAndIdNot(normalizedPhone, id)) {
            throw new ConflictException("PHONE_EXISTS", "Phone number is already in use by another customer");
        }

        customer.setFirstName(request.firstName().trim());
        customer.setLastName(request.lastName().trim());
        customer.setEmail(normalizedEmail);
        customer.setPhone(normalizedPhone);
        customer.setAddress(request.address() != null ? request.address().trim() : null);

        Customer saved = customerRepository.save(customer);

        auditService.record(
                SecurityUtils.currentUserId(),
                "CUSTOMER_UPDATED",
                "Customer",
                String.valueOf(saved.getId()),
                Map.of("customerCode", saved.getCustomerCode())
        );

        return CustomerResponse.from(saved);
    }

    @Transactional
    public CustomerResponse updateStatus(Long id, UpdateCustomerStatusRequest request) {
        Customer customer = findEntityById(id);
        CustomerStatus previousStatus = customer.getStatus();
        customer.setStatus(request.status());

        String reason = request.reason() != null && !request.reason().isBlank()
                ? request.reason().trim()
                : null;

        if (request.status() == CustomerStatus.SUSPENDED) {
            String effectiveReason = reason != null ? reason : "Suspended by administrator";
            customer.setSuspensionReason(effectiveReason);
            customer.setSuspendedAt(java.time.Instant.now());
            customer.setSuspendedByUserId(SecurityUtils.currentUserId());
        } else {
            customer.setSuspensionReason(null);
            customer.setSuspendedAt(null);
            customer.setSuspendedByUserId(null);
        }

        Customer saved = customerRepository.save(customer);

        Map<String, Object> details = new java.util.LinkedHashMap<>();
        details.put("previousStatus", previousStatus.name());
        details.put("newStatus", request.status().name());
        if (saved.getSuspensionReason() != null) {
            details.put("reason", saved.getSuspensionReason());
        }

        auditService.record(
                SecurityUtils.currentUserId(),
                "CUSTOMER_STATUS_UPDATED",
                "Customer",
                String.valueOf(saved.getId()),
                details
        );

        return CustomerResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public Customer findEntityById(Long id) {
        return customerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found with id: " + id));
    }
}
