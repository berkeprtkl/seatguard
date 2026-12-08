export type SeatStatus = 'AVAILABLE' | 'LOCKED' | 'BOOKED';

export type BookingStatus = 'PENDING' | 'CONFIRMED' | 'EXPIRED';

export type LockingStrategy = 'PESSIMISTIC' | 'OPTIMISTIC' | 'NAIVE';

export interface EventItem {
  id: number;
  name: string;
  eventDate: string;
}

export interface SeatItem {
  id: number;
  seatNumber: string;
  price: number;
  status: SeatStatus;
  lockedBy: string | null;
  lockedUntil: string | null;
}

export interface BookingResponse {
  bookingId: number;
  seatId: number;
  seatNumber: string;
  userId: string;
  seatStatus: SeatStatus;
  bookingStatus: BookingStatus;
  lockedUntil: string | null;
}

export interface AttackSimulationResponse {
  seatId: number;
  seatNumber: string;
  strategy: LockingStrategy;
  totalRequests: number;
  successCount: number;
  rejectedCount: number;
  optimisticConflictCount: number;
  seatUnavailableCount: number;
  otherErrorCount: number;
  dbBookingCount: number;
  finalSeatStatus: SeatStatus;
  finalLockedBy: string | null;
  winningUsers: string[];
  elapsedMs: number;
  doubleBookingDetected: boolean;
}

export interface ApiError {
  status: number;
  error: string;
  message: string;
  timestamp?: string;
}
