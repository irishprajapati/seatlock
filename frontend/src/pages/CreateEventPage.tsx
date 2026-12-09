import { useState } from 'react';
import type { FormEvent } from 'react';
import { ApiError, api, type Event } from '../api';
import { errorMessage, formatAmount, formatDateTime } from '../format';

interface Props {
  onBack: () => void;
}

const MAX_ROWS = 100;
const MAX_SEATS_PER_ROW = 100;

/** Defaults for a new event; also the values "Create another" goes back to. */
const DEFAULT_ROWS = '10';
const DEFAULT_SEATS_PER_ROW = '12';
const DEFAULT_PRICE = '49.50';

/** "2027-03-14T19:30" - what <input type="datetime-local"> wants. */
function toLocalInput(date: Date): string {
  const pad = (value: number) => String(value).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(
    date.getHours(),
  )}:${pad(date.getMinutes())}`;
}

function defaultStart(): string {
  const start = new Date();
  start.setDate(start.getDate() + 7);
  start.setHours(19, 30, 0, 0);
  return toLocalInput(start);
}

export default function CreateEventPage({ onBack }: Props) {
  const [name, setName] = useState('');
  const [venue, setVenue] = useState('');
  const [startsAt, setStartsAt] = useState(defaultStart);
  const [rows, setRows] = useState(DEFAULT_ROWS);
  const [seatsPerRow, setSeatsPerRow] = useState(DEFAULT_SEATS_PER_ROW);
  const [price, setPrice] = useState(DEFAULT_PRICE);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [created, setCreated] = useState<Event | null>(null);

  const seatCount = Number(rows) * Number(seatsPerRow);

  async function submit(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const start = new Date(startsAt);
      if (Number.isNaN(start.getTime())) {
        setError('Pick a valid start date and time.');
        return;
      }
      const result = await api.createEvent({
        name: name.trim(),
        venue: venue.trim(),
        startsAt: start.toISOString(),
        rows: Number(rows),
        seatsPerRow: Number(seatsPerRow),
        price: Number(price),
      });
      setCreated(result);
    } catch (failure) {
      const fields = failure instanceof ApiError ? failure.fieldErrors() : null;
      setError(fields ?? errorMessage(failure));
    } finally {
      setBusy(false);
    }
  }

  /** Back to an empty form: the defaults of a first visit, with no leftover error. */
  function resetForm() {
    setCreated(null);
    setName('');
    setVenue('');
    setStartsAt(defaultStart());
    setRows(DEFAULT_ROWS);
    setSeatsPerRow(DEFAULT_SEATS_PER_ROW);
    setPrice(DEFAULT_PRICE);
    setError(null);
  }

  if (created) {
    return (
      <section className="stack">
        <header className="section-head">
          <div>
            <h2>Event created</h2>
            <p className="muted">{created.totalSeats} seats are on sale now.</p>
          </div>
        </header>

        <div className="card stack">
          <h3>{created.name}</h3>
          <p className="muted">{created.venue}</p>
          <p>{formatDateTime(created.startsAt)}</p>
          <div className="row between">
            <span className="price">{formatAmount(created.price)}</span>
            <span className="muted">
              {created.rowCount} rows × {created.seatsPerRow}
            </span>
          </div>
        </div>

        <div className="row gap">
          <button className="button primary" onClick={onBack}>
            Back to events
          </button>
          <button className="button ghost" onClick={resetForm}>
            Create another
          </button>
        </div>
      </section>
    );
  }

  return (
    <section className="stack">
      <header className="section-head">
        <div>
          <h2>New event</h2>
          <p className="muted">
            The server generates every seat from the row layout. Admins only.
          </p>
        </div>
        <button className="button" onClick={onBack}>
          Cancel
        </button>
      </header>

      <form className="card form-card stack" onSubmit={submit}>
        <label>
          Name
          <input
            value={name}
            onChange={(event) => setName(event.target.value)}
            required
            maxLength={160}
            placeholder="Midnight Jazz Quartet"
          />
        </label>
        <label>
          Venue
          <input
            value={venue}
            onChange={(event) => setVenue(event.target.value)}
            required
            maxLength={200}
            placeholder="Blue Note Hall"
          />
        </label>
        <label>
          Starts at
          <input
            type="datetime-local"
            value={startsAt}
            min={toLocalInput(new Date())}
            onChange={(event) => setStartsAt(event.target.value)}
            required
          />
        </label>

        <div className="form-grid">
          <label>
            Rows
            <input
              type="number"
              value={rows}
              min={1}
              max={MAX_ROWS}
              onChange={(event) => setRows(event.target.value)}
              required
            />
          </label>
          <label>
            Seats per row
            <input
              type="number"
              value={seatsPerRow}
              min={1}
              max={MAX_SEATS_PER_ROW}
              onChange={(event) => setSeatsPerRow(event.target.value)}
              required
            />
          </label>
        </div>

        <label>
          Price per seat
          <input
            type="number"
            value={price}
            min={0}
            step="0.01"
            onChange={(event) => setPrice(event.target.value)}
            required
          />
        </label>

        <p className="hint">
          {seatCount > 0 ? `${seatCount} seats will be created.` : 'Enter rows and seats per row.'}
        </p>

        {error && <div className="alert error">{error}</div>}

        <button type="submit" className="button primary" disabled={busy}>
          {busy ? 'Creating…' : 'Create event'}
        </button>
      </form>
    </section>
  );
}
