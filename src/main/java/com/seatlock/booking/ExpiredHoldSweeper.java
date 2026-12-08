package com.seatlock.booking;

import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Releases expired holds on a fixed delay. The sweep is only a tidy-up: correctness does not depend
 * on it, because confirm re-checks the deadline and a new hold reclaims stale seats under lock.
 * <p>
 * Django analogue: a Celery beat task or a cron management command. {@code fixedDelay} means the
 * next run starts after the previous one finishes, so slow sweeps never pile up.
 */
@Component
@ConditionalOnProperty(prefix = "app.hold", name = "sweeper-enabled", havingValue = "true", matchIfMissing = true)
public class ExpiredHoldSweeper {

    private static final Logger log = LoggerFactory.getLogger(ExpiredHoldSweeper.class);
    private static final int BATCH_SIZE = 200;

    private final BookingRepository bookings;
    private final HoldExpiryService holdExpiryService;

    public ExpiredHoldSweeper(BookingRepository bookings, HoldExpiryService holdExpiryService) {
        this.bookings = bookings;
        this.holdExpiryService = holdExpiryService;
    }

    @Scheduled(fixedDelayString = "${app.hold.expiry-sweep-interval:PT30S}")
    public void releaseExpiredHolds() {
        List<Long> expired = bookings.findIdsByStatusAndExpiresAtBefore(BookingStatus.HELD, Instant.now()).stream()
                .limit(BATCH_SIZE)
                .toList();
        if (expired.isEmpty()) {
            return;
        }
        int released = 0;
        for (Long bookingId : expired) {
            try {
                if (holdExpiryService.expire(bookingId)) {
                    released++;
                }
            } catch (RuntimeException failure) {
                // A lock timeout on one hold must not stop the others.
                log.warn("Could not expire hold {}", bookingId, failure);
            }
        }
        log.info("Hold sweeper expired {} of {} candidate(s)", released, expired.size());
    }
}
