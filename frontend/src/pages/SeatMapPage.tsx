import { useCallback, useEffect, useState } from 'react';
import { ApiError, api, type Booking, type SeatMap } from '../api';
import { errorMessage, formatAmount, formatCountdown, formatDateTime } from '../format';
import { secondsUntil, useNow } from '../hooks';

const MAX_SEATS = 6;

interface Props {
  eventId: number;
  onBack: () => void;
  onBooked: () => void;
}

export default function SeatMapPage({ eventId, onBack, onBooked }: Props) {
  const [map, setMap] = useState<SeatMap | null>(null);
  const [selected, setSelected] = useState<number[]>([]);
  const [hold, setHold] = useState<Booking | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const now = useNow(1000);

  const load = useCallback(async () => {
    try {
      setMap(await api.seatMap(eventId));
    } catch (failure) {
      setError(errorMessage(failure));
    }
  }, [eventId]);

  useEffect(() => {
    void load();
  }, [load]);

  const holdExpired = hold !== null && hold.status === 'HELD' && secondsUntil(hold.expiresAt, now) === 0;
  const remaining = hold ? secondsUntil(hold.expiresAt, now) : 0;

  function toggleSeat(seatId: number) {
    if (hold) return;
    setNotice(null);
    if (selected.includes(seatId)) {
      setSelected(selected.filter((id) => id !== seatId));
      return;
    }
    if (selected.length >= MAX_SEATS) {
      setNotice(`You can hold at most ${MAX_SEATS} seats.`);
      return;
    }
    setSelected([...selected, seatId]);
  }

  async function run(action: () => Promise<void>) {
    setBusy(true);
    setError(null);
    setNotice(null);
    try {
      await action();
    } catch (failure) {
      // 409 means somebody beat us to a seat: the map is stale, so refresh it.
      if (failure instanceof ApiError && failure.status === 409) {
        await load();
      }
      setError(errorMessage(failure));
    } finally {
      setBusy(false);
    }
  }

  const holdSeats = () =>
    run(async () => {
      const booking = await api.hold(eventId, selected);
      setHold(booking);
      setSelected([]);
      setNotice(
        `Seats held. Confirm within ${formatCountdown(
          secondsUntil(booking.expiresAt, Date.now()),
        )}.`,
      );
      await load();
    });

  const confirmHold = () =>
    run(async () => {
      if (!hold) return;
      const confirmed = await api.confirm(hold.id);
      setHold(confirmed);
      setNotice('Booking confirmed.');
      onBooked();
      await load();
    });

  const cancelHold = () =>
    run(async () => {
      if (!hold) return;
      await api.cancel(hold.id);
      setHold(null);
      setNotice('Hold cancelled, seats released.');
      await load();
    });

  if (!map) {
    return (
      <section className="stack">
        <button className="button ghost" onClick={onBack}>
          ← Back
        </button>
        {error ? <div className="alert error">{error}</div> : <p className="muted">Loading seats…</p>}
      </section>
    );
  }

  return (
    <section className="stack">
      <header className="section-head">
        <div>
          <button className="button ghost" onClick={onBack}>
            ← Events
          </button>
          <h2>{map.name}</h2>
          <p className="muted">
            {map.venue} · {formatDateTime(map.startsAt)} · {formatAmount(map.price)} per seat
          </p>
        </div>
        <div className="counters">
          <span className="pill available">{map.availableSeats} free</span>
          <span className="pill held">{map.heldSeats} held</span>
          <span className="pill booked">{map.bookedSeats} sold</span>
        </div>
      </header>

      {error && <div className="alert error">{error}</div>}
      {notice && <div className="alert info">{notice}</div>}

      <div className="card stage">
        <p className="stage-label">STAGE</p>
        <div className="seat-grid">
          {map.rows.map((row) => (
            <div key={row.row} className="seat-row">
              <span className="row-label">Row {row.row}</span>
              <div className="seats">
                {row.seats.map((seat) => {
                  const isSelected = selected.includes(seat.id);
                  const disabled = seat.status !== 'AVAILABLE' || hold !== null;
                  return (
                    <button
                      key={seat.id}
                      type="button"
                      title={`Seat ${seat.number} · ${seat.status}`}
                      aria-label={`Row ${row.row} seat ${seat.number}, ${seat.status}`}
                      aria-pressed={isSelected}
                      disabled={disabled}
                      onClick={() => toggleSeat(seat.id)}
                      className={`seat ${seat.status.toLowerCase()}${isSelected ? ' selected' : ''}`}
                    >
                      {seat.number}
                    </button>
                  );
                })}
              </div>
            </div>
          ))}
        </div>
      </div>

      <div className="card hold-bar">
        {hold === null ? (
          <>
            <div>
              <strong>
                {selected.length === 0
                  ? 'Select up to 6 seats'
                  : `${selected.length} seat${selected.length === 1 ? '' : 's'} selected`}
              </strong>
              <p className="muted">Held seats are reserved for you for 5 minutes.</p>
            </div>
            <button
              className="button primary"
              disabled={selected.length === 0 || busy}
              onClick={() => void holdSeats()}
            >
              {busy ? 'Holding…' : `Hold ${selected.length || ''} seat${selected.length === 1 ? '' : 's'}`}
            </button>
          </>
        ) : (
          <>
            <div>
              <strong>
                Booking #{hold.id} · {hold.status}
              </strong>
              <p className="muted">
                {hold.seatCount} seat{hold.seatCount === 1 ? '' : 's'} ·{' '}
                {formatAmount(hold.totalAmount)} total ·{' '}
                {hold.status === 'HELD'
                  ? holdExpired
                    ? 'hold expired'
                    : `expires in ${formatCountdown(remaining)}`
                  : 'confirmed'}
              </p>
            </div>
            {hold.status === 'HELD' ? (
              <div className="row gap">
                <button className="button" disabled={busy} onClick={() => void cancelHold()}>
                  Release
                </button>
                <button
                  className="button primary"
                  disabled={busy || holdExpired}
                  onClick={() => void confirmHold()}
                >
                  {busy ? 'Confirming…' : 'Confirm booking'}
                </button>
              </div>
            ) : (
              <button className="button" onClick={onBack}>
                Back to events
              </button>
            )}
          </>
        )}
      </div>

      <div className="legend">
        <span>
          <i className="seat available" /> available
        </span>
        <span>
          <i className="seat held" /> held
        </span>
        <span>
          <i className="seat booked" /> sold
        </span>
        <span>
          <i className="seat selected" /> yours
        </span>
      </div>
    </section>
  );
}
