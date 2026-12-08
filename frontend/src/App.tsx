import { useState } from 'react';
import { useAuth } from './auth';
import AuthPage from './pages/AuthPage';
import BookingsPage from './pages/BookingsPage';
import CreateEventPage from './pages/CreateEventPage';
import EventsPage from './pages/EventsPage';
import SeatMapPage from './pages/SeatMapPage';

type View =
  | { name: 'events' }
  | { name: 'seats'; eventId: number }
  | { name: 'bookings' }
  | { name: 'create' };

export default function App() {
  const { user, booting, logout } = useAuth();
  const [view, setView] = useState<View>({ name: 'events' });

  if (booting) {
    return (
      <div className="auth-shell">
        <p className="muted">Loading…</p>
      </div>
    );
  }

  if (!user) {
    return <AuthPage />;
  }

  return (
    <div className="app">
      <nav className="topbar">
        <button
          className="brand as-button"
          onClick={() => setView({ name: 'events' })}
          title="SeatLock home"
        >
          Seat<span>Lock</span>
        </button>
        <div className="row gap">
          {user.role === 'ADMIN' && (
            <button
              className={view.name === 'create' ? 'nav-link active' : 'nav-link'}
              onClick={() => setView({ name: 'create' })}
            >
              New event
            </button>
          )}
          <button
            className={view.name === 'bookings' ? 'nav-link active' : 'nav-link'}
            onClick={() => setView({ name: 'bookings' })}
          >
            My bookings
          </button>
          <span className="user-chip" title={user.email}>
            {user.fullName}
            <em>{user.role}</em>
          </span>
          <button className="button ghost" onClick={logout}>
            Sign out
          </button>
        </div>
      </nav>

      <main className="container">
        {view.name === 'events' && (
          <EventsPage onOpenSeats={(eventId) => setView({ name: 'seats', eventId })} />
        )}
        {view.name === 'seats' && (
          <SeatMapPage
            eventId={view.eventId}
            onBack={() => setView({ name: 'events' })}
            onBooked={() => setView({ name: 'bookings' })}
          />
        )}
        {view.name === 'bookings' && <BookingsPage />}
        {view.name === 'create' && (
          <CreateEventPage
            onOpenSeats={(eventId) => setView({ name: 'seats', eventId })}
            onBack={() => setView({ name: 'events' })}
          />
        )}
      </main>
    </div>
  );
}
