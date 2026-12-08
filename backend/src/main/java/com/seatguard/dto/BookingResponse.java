package com.seatguard.dto;

import com.seatguard.domain.Booking;
import com.seatguard.domain.BookingStatus;
import com.seatguard.domain.Seat;
import com.seatguard.domain.SeatStatus;
import java.time.Instant;

public record BookingResponse(
        Long bookingId,
        Long seatId,
        String seatNumber,
        String userId,
        SeatStatus seatStatus,
        BookingStatus bookingStatus,
        Instant lockedUntil
) {
    public static BookingResponse from(Booking booking, Seat seat) {
        return new BookingResponse(
                booking.getId(),
                seat.getId(),
                seat.getSeatNumber(),
                booking.getUserId(),
                seat.getStatus(),
                booking.getStatus(),
                seat.getLockedUntil()
        );
    }
}
