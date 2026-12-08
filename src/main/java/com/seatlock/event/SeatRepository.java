package com.seatlock.event;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SeatRepository extends JpaRepository<Seat, Long> {

    List<Seat> findByEventIdOrderBySeatRowAscSeatNumberAsc(Long eventId);

    long countByEventIdAndStatus(Long eventId, SeatStatus status);

    /**
     * The lock of the whole design: {@code SELECT ... FOR UPDATE} over the requested seats,
     * ordered by id so every transaction queues in the same order.
     * <p>
     * Written as native SQL on purpose. {@code @Lock(PESSIMISTIC_WRITE)} would let Hibernate pick
     * the lock clause, and on PostgreSQL it emits {@code FOR NO KEY UPDATE}, which does not
     * conflict with the {@code FOR KEY SHARE} taken by foreign-key checks. {@code FOR UPDATE} is
     * the stronger, explicit promise this design relies on, and locking order is what prevents
     * deadlocks: two requests asking for the same seats in different id order is exactly how seat
     * booking systems deadlock under load.
     */
    @Query(value = """
           SELECT * FROM seats
           WHERE event_id = :eventId AND id IN (:ids)
           ORDER BY id
           FOR UPDATE
           """, nativeQuery = true)
    List<Seat> lockByIdsForEvent(@Param("eventId") Long eventId, @Param("ids") Collection<Long> ids);

    /** Same lock without the event filter, for confirm/cancel/sweeper which already know the owner. */
    @Query(value = """
           SELECT * FROM seats
           WHERE id IN (:ids)
           ORDER BY id
           FOR UPDATE
           """, nativeQuery = true)
    List<Seat> lockByIds(@Param("ids") Collection<Long> ids);
}
