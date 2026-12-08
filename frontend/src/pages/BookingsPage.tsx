import { useCallback, useEffect, useState } from 'react';
import { ApiError, api, type Booking } from '../api';
import { errorMessage, formatAmount, formatCountdown, formatDateTime } from '../format';
import { secondsUntil, useNow } from '../hooks';

export default function BookingsPage() {
  const [bookings, setBookings] = useState<Booking[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<number | null>(null);
  const now = useNow(1000);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const result = await api.bookings(0, 50);
      setBookings(result.content);
    } catch (failure) {
      setError(errorMessage(failure));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  async function act(bookingId: number, action: () => Promise<Booking>) {
    setBusyId(bookingId);
    setError(null);
    try {
      const updated = await action();
      setBookings((current) => current.map((b) => (b.id === bookingId ? updated : b)));
    } catch (failure) {
      if (failure instanceof ApiError && (failure.status === 409 || failure.status === 404)) {
        await load();
      }
      setError(errorMessage(failure));
    } finally {
      setBusyId(null);
    }
  }

  return (
    <section className="stack">
      <header className="section-head">
        <div>
          <h2>My bookings</h2>
          <p className="muted">{bookings.length} total</p>
        </div>
        <button className="button" onClick={() => void load()} disabled={loading}>
          Refresh
        </button>
      </header>

      {error && <div className="alert error">{error}</div>}

      {loading && bookings.length === 0 ? (
        <p className="muted">Loading…</p>
      ) : bookings.length === 0 ? (
        <div className="card empty">
          <p>No bookings yet.</p>
          <p className="muted">Pick an event and hold some seats.</p>
        </div>
      ) : (
        <div className="stack">
          {bookings.map((booking) => {
            const remaining = secondsUntil(booking.expiresAt, now);
            const live = booking.status === 'HELD' && remaining > 0;
            return (
              <article key={booking.id} className="card booking-row">
                <div>
                  <h3>
                    {booking.eventName}{' '}
                    <span className={`status ${booking.status.toLowerCase()}`}>{booking.status}</span>
                  </h3>
                  <p className="muted">
                    #{booking.id} · {booking.seatCount} seat{booking.seatCount === 1 ? '' : 's'} ·{' '}
                    {formatAmount(booking.totalAmount)} · booked {formatDateTime(booking.createdAt)}
                  </p>
                  {booking.status === 'HELD' && (
                    <p className={live ? 'countdown' : 'countdown expired'}>
                      {live
                        ? `Confirm within ${formatCountdown(remaining)}`
                        : 'Hold expired — these seats are back on sale.'}
                    </p>
                  )}
                </div>
                {booking.status === 'HELD' && (
                  <div className="row gap">
                    <button
                      className="button"
                      disabled={busyId === booking.id || !live}
                      onClick={() => void act(booking.id, () => api.cancel(booking.id))}
                    >
                      Release
                    </button>
                    <button
                      className="button primary"
                      disabled={busyId === booking.id || !live}
                      onClick={() => void act(booking.id, () => api.confirm(booking.id))}
                    >
                      Confirm
                    </button>
                  </div>
                )}
              </article>
            );
          })}
        </div>
      )}
    </section>
  );
}
