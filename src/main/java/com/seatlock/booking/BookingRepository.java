package com.seatlock.booking;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    @EntityGraph(attributePaths = "event")
    Page<Booking> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);

    /** Owner-scoped lookup: another user's booking id simply does not exist for this caller. */
    @EntityGraph(attributePaths = "event")
    Optional<Booking> findByIdAndUserId(Long id, Long userId);

    /**
     * Locks the booking row so confirm, cancel and the sweeper are serialised per booking.
     * This is always the first lock a transaction takes.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.id = :id and b.user.id = :userId")
    Optional<Booking> findByIdAndUserIdForUpdate(@Param("id") Long id, @Param("userId") Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.id = :id")
    Optional<Booking> findByIdForUpdate(@Param("id") Long id);

    /** Candidate holds for the sweeper; the state is re-checked under the row lock before acting. */
    @Query("select b.id from Booking b where b.status = :status and b.expiresAt <= :now order by b.expiresAt")
    List<Long> findIdsByStatusAndExpiresAtBefore(@Param("status") BookingStatus status, @Param("now") Instant now);
}
