package com.seatlock.user;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data generates the implementation from the method name at startup.
 * <p>
 * Django analogue: a custom {@code Manager} / {@code QuerySet}, except you write no query code.
 */
public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);
}
