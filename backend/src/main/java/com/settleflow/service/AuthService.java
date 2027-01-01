package com.settleflow.service;

import com.settleflow.domain.User;
import com.settleflow.domain.WalletAccount;
import com.settleflow.dto.ApiDtos.*;
import com.settleflow.exception.ApiException;
import com.settleflow.repository.UserRepository;
import com.settleflow.repository.WalletAccountRepository;
import com.settleflow.security.JwtService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class AuthService {
    private final UserRepository userRepository;
    private final WalletAccountRepository walletRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(
            UserRepository userRepository,
            WalletAccountRepository walletRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService) {
        this.userRepository = userRepository;
        this.walletRepository = walletRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest req) {
        String email = req.email().toLowerCase().trim();
        if (userRepository.existsByEmail(email)) {
            throw ApiException.conflict("EMAIL_EXISTS", "An account with this email already exists");
        }

        User user = new User(
                UUID.randomUUID(),
                req.name().trim(),
                email,
                passwordEncoder.encode(req.password()),
                extractInitials(req.name())
        );
        userRepository.save(user);

        // Give every newly registered user a zero-balance INR wallet
        walletRepository.save(new WalletAccount(UUID.randomUUID(), user, 0L));

        String token = jwtService.generateToken(user.getId(), user.getEmail(), user.getName());
        return new AuthResponse(token, toDto(user));
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest req) {
        String email = req.email().toLowerCase().trim();
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> ApiException.unauthorized("Invalid email or password"));

        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            throw ApiException.unauthorized("Invalid email or password");
        }

        String token = jwtService.generateToken(user.getId(), user.getEmail(), user.getName());
        return new AuthResponse(token, toDto(user));
    }

    private static final java.util.Set<String> DEMO_EMAILS = java.util.Set.of(
            "aarav@settleflow.dev",
            "priya@settleflow.dev",
            "rohan@settleflow.dev",
            "meera@settleflow.dev"
    );

    @Transactional(readOnly = true)
    public List<UserDto> listDemoUsers() {
        return userRepository.findAll().stream()
                .filter(u -> DEMO_EMAILS.contains(u.getEmail()))
                .map(AuthService::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<UserDto> listAllUsers() {
        return userRepository.findAll().stream()
                .map(AuthService::toDto)
                .toList();
    }

    public static UserDto toDto(User u) {
        return new UserDto(u.getId(), u.getName(), u.getEmail(), u.getAvatarInitials());
    }

    public static String extractInitials(String name) {
        String cleaned = name.trim();
        if (cleaned.isEmpty()) return "U";
        String initials = Arrays.stream(cleaned.split("\\s+"))
                .filter(s -> !s.isEmpty())
                .limit(2)
                .map(s -> String.valueOf(Character.toUpperCase(s.charAt(0))))
                .collect(Collectors.joining());
        return initials.isEmpty() ? "U" : initials;
    }
}
