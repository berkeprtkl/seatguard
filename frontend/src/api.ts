import type {
  ApiError,
  AttackSimulationResponse,
  BookingResponse,
  EventItem,
  LockingStrategy,
  SeatItem,
} from './types';

const API_BASE = 'http://localhost:8080/api';

async function handleResponse<T>(response: Response): Promise<T> {
  if (!response.ok) {
    let errBody: ApiError | null = null;
    try {
      errBody = (await response.json()) as ApiError;
    } catch {
      // JSON olmayan hata gövdesi
    }
    const msg = errBody?.message || `HTTP ${response.status} hatası oluştu`;
    throw new Error(msg);
  }
  return (await response.json()) as T;
}

export async function fetchEvents(): Promise<EventItem[]> {
  const res = await fetch(`${API_BASE}/events`);
  return handleResponse<EventItem[]>(res);
}

export async function fetchSeats(eventId: number): Promise<SeatItem[]> {
  const res = await fetch(`${API_BASE}/events/${eventId}/seats`);
  return handleResponse<SeatItem[]>(res);
}

export async function resetEventHall(eventId: number): Promise<{ message: string; resetSeats: number }> {
  const res = await fetch(`${API_BASE}/events/${eventId}/reset`, {
    method: 'POST',
  });
  return handleResponse<{ message: string; resetSeats: number }>(res);
}

export async function lockSeatApi(params: {
  seatId: number;
  userId: string;
  strategy: LockingStrategy;
  idempotencyKey: string;
  lockDurationSeconds?: number;
}): Promise<BookingResponse> {
  const res = await fetch(`${API_BASE}/seats/${params.seatId}/lock?strategy=${params.strategy}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'Idempotency-Key': params.idempotencyKey,
    },
    body: JSON.stringify({
      userId: params.userId,
      lockDurationSeconds: params.lockDurationSeconds ?? null,
    }),
  });
  return handleResponse<BookingResponse>(res);
}

export async function confirmBookingApi(params: {
  seatId: number;
  userId: string;
  idempotencyKey: string;
}): Promise<BookingResponse> {
  const res = await fetch(`${API_BASE}/seats/${params.seatId}/confirm`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'Idempotency-Key': params.idempotencyKey,
    },
    body: JSON.stringify({
      userId: params.userId,
    }),
  });
  return handleResponse<BookingResponse>(res);
}

export async function simulateAttackApi(params: {
  seatId: number;
  users: number;
  strategy: LockingStrategy;
}): Promise<AttackSimulationResponse> {
  const res = await fetch(
    `${API_BASE}/seats/${params.seatId}/simulate-attack?users=${params.users}&strategy=${params.strategy}`,
    {
      method: 'POST',
    }
  );
  return handleResponse<AttackSimulationResponse>(res);
}
