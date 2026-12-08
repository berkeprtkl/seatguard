package com.seatguard.dto;

import com.seatguard.domain.LockingStrategy;
import com.seatguard.domain.SeatStatus;
import java.util.List;

public record AttackSimulationResponse(
        Long seatId,
        String seatNumber,
        LockingStrategy strategy,
        int totalRequests,
        int successCount,
        int rejectedCount,
        int optimisticConflictCount,
        int seatUnavailableCount,
        int otherErrorCount,
        long dbBookingCount,
        SeatStatus finalSeatStatus,
        String finalLockedBy,
        List<String> winningUsers,
        long elapsedMs,
        boolean doubleBookingDetected
) {
}
