package com.velorax.security;

import com.velorax.audit.service.AuditService;
import com.velorax.common.exception.ConflictException;
import com.velorax.common.exception.ResourceNotFoundException;
import com.velorax.customer.entity.Customer;
import com.velorax.customer.entity.CustomerStatus;
import com.velorax.customer.repository.CustomerRepository;
import com.velorax.security.dto.AuthResponse;
import com.velorax.security.dto.LoginRequest;
import com.velorax.security.dto.RegisterRequest;
import com.velorax.security.entity.Role;
import com.velorax.security.entity.User;
import com.velorax.security.repository.RoleRepository;
import com.velorax.security.repository.UserRepository;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Handles customer registration and JWT-based authentication.
 */
@Service
public class AuthService {

    private static final String ROLE_CUSTOMER = "ROLE_CUSTOMER";

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final CustomerRepository customerRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final AuditService auditService;

    public AuthService(
            UserRepository userRepository,
            RoleRepository roleRepository,
            CustomerRepository customerRepository,
            PasswordEncoder passwordEncoder,
            AuthenticationManager authenticationManager,
            JwtService jwtService,
            AuditService auditService) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.customerRepository = customerRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.auditService = auditService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedUsername = request.username().trim();
        String normalizedEmail = request.email().trim().toLowerCase();
        String normalizedPhone = request.phone().trim();
        String normalizedNationalId = request.nationalId().trim();

        if (userRepository.existsByUsername(normalizedUsername)) {
            throw new ConflictException("USERNAME_EXISTS", "Username is already taken");
        }
        if (userRepository.existsByEmail(normalizedEmail) || customerRepository.existsByEmail(normalizedEmail)) {
            throw new ConflictException("EMAIL_EXISTS", "Email address is already registered");
        }
        if (customerRepository.existsByPhone(normalizedPhone)) {
            throw new ConflictException("PHONE_EXISTS", "Phone number is already registered");
        }
        if (customerRepository.existsByNationalId(normalizedNationalId)) {
            throw new ConflictException("NATIONAL_ID_EXISTS", "National ID is already registered");
        }

        Role customerRole = roleRepository.findByName(ROLE_CUSTOMER)
                .orElseThrow(() -> new ResourceNotFoundException("Default role ROLE_CUSTOMER is not configured"));

        User user = new User(normalizedUsername, normalizedEmail, passwordEncoder.encode(request.password()));
        user.addRole(customerRole);
        User savedUser = userRepository.save(user);

        String customerCode = generateCustomerCode();
        Customer customer = new Customer(
                savedUser,
                customerCode,
                request.firstName().trim(),
                request.lastName().trim(),
                normalizedEmail,
                normalizedPhone,
                normalizedNationalId,
                request.dateOfBirth(),
                request.address() != null ? request.address().trim() : null
        );
        // Newly self-registered customers require administrator approval before opening bank accounts.
        customer.setStatus(CustomerStatus.INACTIVE);
        Customer savedCustomer = customerRepository.save(customer);

        auditService.record(
                savedUser.getId(),
                "CUSTOMER_REGISTERED",
                "Customer",
                String.valueOf(savedCustomer.getId()),
                Map.of("username", savedUser.getUsername(), "customerCode", customerCode)
        );

        CustomUserDetails principal = new CustomUserDetails(savedUser);
        return buildAuthResponse(principal);
    }

    public AuthResponse login(LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.username().trim(), request.password()));
        CustomUserDetails principal = (CustomUserDetails) authentication.getPrincipal();
        return buildAuthResponse(principal);
    }

    private AuthResponse buildAuthResponse(CustomUserDetails principal) {
        String token = jwtService.generateToken(principal);
        List<String> roles = principal.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .toList();
        return new AuthResponse(
                token,
                "Bearer",
                jwtService.getExpirationMs(),
                principal.getUserId(),
                principal.getUsername(),
                roles
        );
    }

    private String generateCustomerCode() {
        return "CUS-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
    }
}
