package com.seatguard.dto;

import com.seatguard.domain.Seat;
import com.seatguard.domain.SeatStatus;
import java.math.BigDecimal;
import java.time.Instant;

public record SeatResponse(
        Long id,
        String seatNumber,
        BigDecimal price,
        SeatStatus status,
        String lockedBy,
        Instant lockedUntil
) {
    public static SeatResponse from(Seat seat) {
        return new SeatResponse(
                seat.getId(),
                seat.getSeatNumber(),
                seat.getPrice(),
                seat.getStatus(),
                seat.getLockedBy(),
                seat.getLockedUntil()
        );
    }
}
