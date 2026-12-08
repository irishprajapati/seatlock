/** Types mirror the backend DTOs. Keep them in sync with com.seatlock.*.dto. */

export type Role = 'USER' | 'ADMIN';
export type SeatStatus = 'AVAILABLE' | 'HELD' | 'BOOKED';
export type BookingStatus = 'HELD' | 'CONFIRMED' | 'CANCELLED' | 'EXPIRED';

export interface User {
  id: number;
  email: string;
  fullName: string;
  role: Role;
}

export interface AuthResponse {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
  user: User;
}

export interface EventSummary {
  id: number;
  name: string;
  venue: string;
  startsAt: string;
  price: number;
  totalSeats: number;
}

export interface Seat {
  id: number;
  number: number;
  status: SeatStatus;
}

export interface SeatRow {
  row: number;
  seats: Seat[];
}

export interface SeatMap {
  eventId: number;
  name: string;
  venue: string;
  startsAt: string;
  price: number;
  totalSeats: number;
  availableSeats: number;
  heldSeats: number;
  bookedSeats: number;
  rows: SeatRow[];
}

export interface Booking {
  id: number;
  eventId: number;
  eventName: string;
  status: BookingStatus;
  seatCount: number;
  totalAmount: number;
  seatIds: number[];
  createdAt: string;
  expiresAt: string;
  confirmedAt: string | null;
  cancelledAt: string | null;
}

export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  hasNext: boolean;
}

/** RFC 9457 problem+json body the API returns for every error. */
export interface Problem {
  title?: string;
  status?: number;
  detail?: string;
  errors?: Record<string, string>;
}

export class ApiError extends Error {
  readonly status: number;
  readonly problem: Problem;

  constructor(status: number, problem: Problem) {
    super(problem.detail ?? problem.title ?? `Request failed (${status})`);
    this.name = 'ApiError';
    this.status = status;
    this.problem = problem;
  }

  /** Flattens field errors into one readable line, if the API sent any. */
  fieldErrors(): string | null {
    const errors = this.problem.errors;
    if (!errors) return null;
    return Object.entries(errors)
      .map(([field, message]) => `${field}: ${message}`)
      .join(', ');
  }
}

const TOKEN_KEY = 'seatlock.accessToken';

export const tokenStore = {
  get: () => localStorage.getItem(TOKEN_KEY),
  set: (token: string) => localStorage.setItem(TOKEN_KEY, token),
  clear: () => localStorage.removeItem(TOKEN_KEY),
};

async function request<T>(path: string, options: RequestInit = {}): Promise<T> {
  const headers = new Headers(options.headers);
  headers.set('Accept', 'application/json');
  if (options.body) headers.set('Content-Type', 'application/json');

  const token = tokenStore.get();
  if (token) headers.set('Authorization', `Bearer ${token}`);

  const response = await fetch(path, { ...options, headers });
  const text = await response.text();
  const body = text ? JSON.parse(text) : null;

  if (!response.ok) {
    if (response.status === 401) tokenStore.clear();
    throw new ApiError(response.status, (body ?? {}) as Problem);
  }
  return body as T;
}

const json = (value: unknown) => JSON.stringify(value);

export const api = {
  register: (email: string, password: string, fullName: string) =>
    request<User>('/api/v1/auth/register', {
      method: 'POST',
      body: json({ email, password, fullName }),
    }),

  login: (email: string, password: string) =>
    request<AuthResponse>('/api/v1/auth/login', {
      method: 'POST',
      body: json({ email, password }),
    }),

  me: () => request<User>('/api/v1/auth/me'),

  events: (page = 0, size = 20) =>
    request<Page<EventSummary>>(`/api/v1/events?page=${page}&size=${size}`),

  seatMap: (eventId: number) => request<SeatMap>(`/api/v1/events/${eventId}/seats`),

  hold: (eventId: number, seatIds: number[]) =>
    request<Booking>(`/api/v1/events/${eventId}/holds`, {
      method: 'POST',
      body: json({ seatIds }),
    }),

  confirm: (bookingId: number) =>
    request<Booking>(`/api/v1/bookings/${bookingId}/confirm`, { method: 'POST' }),

  cancel: (bookingId: number) =>
    request<Booking>(`/api/v1/bookings/${bookingId}`, { method: 'DELETE' }),

  bookings: (page = 0, size = 20) =>
    request<Page<Booking>>(`/api/v1/bookings?page=${page}&size=${size}`),
};
