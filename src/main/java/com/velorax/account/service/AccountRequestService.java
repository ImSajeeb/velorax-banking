package com.velorax.account.service;

import com.velorax.account.dto.AccountRequestResponse;
import com.velorax.account.dto.AccountResponse;
import com.velorax.account.dto.CreateAccountRequest;
import com.velorax.account.dto.CreateAccountRequestDto;
import com.velorax.account.dto.ReviewAccountRequestDto;
import com.velorax.account.entity.Account;
import com.velorax.account.entity.AccountRequest;
import com.velorax.account.entity.AccountRequestStatus;
import com.velorax.account.entity.AccountType;
import com.velorax.account.repository.AccountRepository;
import com.velorax.account.repository.AccountRequestRepository;
import com.velorax.account.repository.AccountTypeRepository;
import com.velorax.audit.service.AuditService;
import com.velorax.common.exception.BusinessException;
import com.velorax.common.exception.ResourceNotFoundException;
import com.velorax.common.response.PagedResponse;
import com.velorax.customer.entity.Customer;
import com.velorax.customer.entity.CustomerStatus;
import com.velorax.customer.repository.CustomerRepository;
import com.velorax.security.SecurityUtils;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Map;

/**
 * Manages customer requests to open new bank accounts and administrator approvals/rejections.
 */
@Service
public class AccountRequestService {

    private static final String DEFAULT_CURRENCY = "BDT";

    private final AccountRequestRepository requestRepository;
    private final CustomerRepository customerRepository;
    private final AccountTypeRepository accountTypeRepository;
    private final AccountRepository accountRepository;
    private final AccountService accountService;
    private final AuditService auditService;
    private final Clock clock;

    public AccountRequestService(
            AccountRequestRepository requestRepository,
            CustomerRepository customerRepository,
            AccountTypeRepository accountTypeRepository,
            AccountRepository accountRepository,
            AccountService accountService,
            AuditService auditService,
            Clock clock) {
        this.requestRepository = requestRepository;
        this.customerRepository = customerRepository;
        this.accountTypeRepository = accountTypeRepository;
        this.accountRepository = accountRepository;
        this.accountService = accountService;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional
    public AccountRequestResponse submitRequest(CreateAccountRequestDto dto) {
        Long currentUserId = SecurityUtils.currentUserId();
        Customer customer = customerRepository.findByUserId(currentUserId)
                .orElseThrow(() -> new ResourceNotFoundException("No customer profile linked to your user"));

        if (customer.getStatus() != CustomerStatus.ACTIVE) {
            String msg = customer.getStatus() == CustomerStatus.INACTIVE
                    ? "Your profile is waiting for admin approval before you can request a bank account."
                    : "Your profile is suspended and cannot request a new bank account.";
            throw new BusinessException("CUSTOMER_NOT_ACTIVE", msg);
        }

        String typeCode = dto.accountTypeCode().trim().toUpperCase();
        AccountType accountType = accountTypeRepository.findByCode(typeCode)
                .orElseThrow(() -> new ResourceNotFoundException("Account type not found: " + typeCode));
        if (!accountType.isActive()) {
            throw new BusinessException("ACCOUNT_TYPE_INACTIVE", "Account type is inactive: " + typeCode);
        }

        String currency = dto.currency() != null && !dto.currency().isBlank()
                ? dto.currency().trim().toUpperCase()
                : DEFAULT_CURRENCY;

        AccountRequest request = new AccountRequest(
                customer,
                typeCode,
                currency,
                dto.note() != null && !dto.note().isBlank() ? dto.note().trim() : null
        );
        AccountRequest saved = requestRepository.save(request);

        auditService.record(
                currentUserId,
                "ACCOUNT_REQUEST_SUBMITTED",
                "AccountRequest",
                String.valueOf(saved.getId()),
                Map.of("customerId", customer.getId(), "accountType", typeCode, "currency", currency)
        );

        return AccountRequestResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public PagedResponse<AccountRequestResponse> listMyRequests(Pageable pageable) {
        Customer customer = customerRepository.findByUserId(SecurityUtils.currentUserId()).orElse(null);
        if (customer == null) {
            return PagedResponse.from(Page.empty(pageable));
        }
        return PagedResponse.from(
                requestRepository.findByCustomerIdWithDetails(customer.getId(), pageable)
                        .map(AccountRequestResponse::from)
        );
    }

    @Transactional(readOnly = true)
    public PagedResponse<AccountRequestResponse> listAllRequests(AccountRequestStatus status, Pageable pageable) {
        return PagedResponse.from(
                requestRepository.findAllWithDetails(status, pageable)
                        .map(AccountRequestResponse::from)
        );
    }

    @Transactional
    public AccountRequestResponse approve(Long requestId, ReviewAccountRequestDto dto) {
        AccountRequest req = requestRepository.findWithDetailsById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Account request not found: " + requestId));

        if (req.getStatus() != AccountRequestStatus.PENDING) {
            throw new BusinessException("REQUEST_ALREADY_REVIEWED",
                    "This account request has already been " + req.getStatus());
        }

        AccountResponse created = accountService.openAccount(new CreateAccountRequest(
                req.getCustomer().getId(),
                req.getAccountTypeCode(),
                req.getCurrency()
        ));

        Account accountEntity = accountRepository.getReferenceById(created.id());
        Long adminUserId = SecurityUtils.currentUserId();
        req.setStatus(AccountRequestStatus.APPROVED);
        req.setReviewedByUserId(adminUserId);
        req.setReviewedAt(clock.instant());
        req.setCreatedAccount(accountEntity);
        req.setReviewNote(dto != null && dto.reviewNote() != null && !dto.reviewNote().isBlank()
                ? dto.reviewNote().trim()
                : "Approved by administrator");

        AccountRequest saved = requestRepository.save(req);

        auditService.record(
                adminUserId,
                "ACCOUNT_REQUEST_APPROVED",
                "AccountRequest",
                String.valueOf(saved.getId()),
                Map.of("customerId", req.getCustomer().getId(), "accountNumber", created.accountNumber())
        );

        return AccountRequestResponse.from(saved);
    }

    @Transactional
    public AccountRequestResponse reject(Long requestId, ReviewAccountRequestDto dto) {
        AccountRequest req = requestRepository.findWithDetailsById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Account request not found: " + requestId));

        if (req.getStatus() != AccountRequestStatus.PENDING) {
            throw new BusinessException("REQUEST_ALREADY_REVIEWED",
                    "This account request has already been " + req.getStatus());
        }

        String note = dto != null && dto.reviewNote() != null && !dto.reviewNote().isBlank()
                ? dto.reviewNote().trim()
                : "Rejected by administrator";

        Long adminUserId = SecurityUtils.currentUserId();
        req.setStatus(AccountRequestStatus.REJECTED);
        req.setReviewedByUserId(adminUserId);
        req.setReviewedAt(clock.instant());
        req.setReviewNote(note);

        AccountRequest saved = requestRepository.save(req);

        auditService.record(
                adminUserId,
                "ACCOUNT_REQUEST_REJECTED",
                "AccountRequest",
                String.valueOf(saved.getId()),
                Map.of("customerId", req.getCustomer().getId(), "reason", note)
        );

        return AccountRequestResponse.from(saved);
    }
}
