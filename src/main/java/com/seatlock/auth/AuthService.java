package com.seatlock.auth;

import com.seatlock.auth.dto.AuthResponse;
import com.seatlock.auth.dto.LoginRequest;
import com.seatlock.auth.dto.RegisterRequest;
import com.seatlock.common.ApiException;
import com.seatlock.security.IssuedToken;
import com.seatlock.security.JwtService;
import com.seatlock.user.Role;
import com.seatlock.user.User;
import com.seatlock.user.UserRepository;
import com.seatlock.user.dto.UserResponse;
import java.util.Locale;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Registration and login. Passwords are only ever handled as BCrypt hashes.
 * <p>
 * Django analogue: a DRF view's {@code create()} plus a serializer's {@code validate()}, moved out
 * of the HTTP layer so it can be reused and tested without a request.
 */
@Service
public class AuthService {

    /**
     * A real BCrypt hash of a value nobody can supply. Verifying against it when the email is
     * unknown keeps the response time similar to a wrong password, so login does not reveal
     * which emails are registered.
     */
    private static final String DUMMY_HASH = "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public UserResponse register(RegisterRequest request) {
        String email = normalize(request.email());
        if (users.existsByEmail(email)) {
            throw ApiException.conflict("Email is already registered.");
        }
        User user = new User(email, passwordEncoder.encode(request.password()), request.fullName().trim(), Role.USER);
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException race) {
            // Two concurrent registrations: the unique index on users.email settles it.
            throw ApiException.conflict("Email is already registered.");
        }
        return UserResponse.from(user);
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        Optional<User> found = users.findByEmail(normalize(request.email()));
        // Always run BCrypt, even for an unknown email, so timing does not reveal registrations.
        String hash = found.map(User::getPasswordHash).orElse(DUMMY_HASH);
        boolean passwordMatches = passwordEncoder.matches(request.password(), hash);
        if (found.isEmpty() || !passwordMatches) {
            throw ApiException.unauthorized("Invalid email or password.");
        }
        User user = found.get();
        IssuedToken token = jwtService.issue(user);
        return new AuthResponse(token.value(), "Bearer", token.expiresInSeconds(), UserResponse.from(user));
    }

    @Transactional(readOnly = true)
    public UserResponse currentUser(long userId) {
        return users.findById(userId)
                .map(UserResponse::from)
                .orElseThrow(() -> ApiException.unauthorized("The authenticated account no longer exists."));
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
