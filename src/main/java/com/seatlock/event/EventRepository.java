package com.seatlock.event;

import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EventRepository extends JpaRepository<Event, Long> {

    /** Backs the public "upcoming events" listing; the derived query reads starts_at > :startsAt. */
    Page<Event> findByStartsAtAfter(Instant startsAt, Pageable pageable);
}
