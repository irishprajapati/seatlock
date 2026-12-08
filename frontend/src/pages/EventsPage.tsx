import { useCallback, useEffect, useState } from 'react';
import { api, type EventSummary } from '../api';
import { errorMessage, formatAmount, formatDateTime } from '../format';

interface Props {
  onOpenSeats: (eventId: number) => void;
}

export default function EventsPage({ onOpenSeats }: Props) {
  const [events, setEvents] = useState<EventSummary[]>([]);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(0);
  const [hasNext, setHasNext] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async (targetPage: number) => {
    setLoading(true);
    setError(null);
    try {
      const result = await api.events(targetPage, 9);
      setEvents(result.content);
      setTotal(result.totalElements);
      setHasNext(result.hasNext);
      setPage(result.page);
    } catch (failure) {
      setError(errorMessage(failure));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load(0);
  }, [load]);

  return (
    <section className="stack">
      <header className="section-head">
        <div>
          <h2>Upcoming events</h2>
          <p className="muted">{total} event{total === 1 ? '' : 's'} on sale</p>
        </div>
      </header>

      {error && <div className="alert error">{error}</div>}

      {loading && events.length === 0 ? (
        <p className="muted">Loading…</p>
      ) : events.length === 0 ? (
        <div className="card empty">
          <p>No upcoming events yet.</p>
          <p className="muted">
            Sign in as an admin and create one at <code>POST /api/v1/admin/events</code>, or use
            Swagger UI.
          </p>
        </div>
      ) : (
        <div className="grid cards">
          {events.map((event) => (
            <article key={event.id} className="card event-card">
              <h3>{event.name}</h3>
              <p className="muted">{event.venue}</p>
              <p>{formatDateTime(event.startsAt)}</p>
              <div className="row between">
                <span className="price">{formatAmount(event.price)}</span>
                <span className="muted">{event.totalSeats} seats</span>
              </div>
              <button className="button primary" onClick={() => onOpenSeats(event.id)}>
                Choose seats
              </button>
            </article>
          ))}
        </div>
      )}

      {(page > 0 || hasNext) && (
        <div className="row center gap">
          <button className="button" disabled={page === 0} onClick={() => void load(page - 1)}>
            Previous
          </button>
          <span className="muted">Page {page + 1}</span>
          <button className="button" disabled={!hasNext} onClick={() => void load(page + 1)}>
            Next
          </button>
        </div>
      )}
    </section>
  );
}
