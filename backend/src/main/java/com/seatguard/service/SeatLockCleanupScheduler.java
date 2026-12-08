package com.seatguard.service;

import com.seatguard.domain.BookingStatus;
import com.seatguard.domain.Seat;
import com.seatguard.domain.SeatStatus;
import com.seatguard.repository.BookingRepository;
import com.seatguard.repository.SeatRepository;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class SeatLockCleanupScheduler {

    private static final Logger log = LoggerFactory.getLogger(SeatLockCleanupScheduler.class);

    private final SeatRepository seatRepository;
    private final BookingRepository bookingRepository;

    public SeatLockCleanupScheduler(SeatRepository seatRepository, BookingRepository bookingRepository) {
        this.seatRepository = seatRepository;
        this.bookingRepository = bookingRepository;
    }

    /**
     * Suresi dolmus (locked_until < now) gecici koltuk kilitlerini periyodik olarak temizler.
     * FOR UPDATE SKIP LOCKED sayesinde o an odeme onayinda olan satirlari bloklamadan atlar.
     */
    @Scheduled(fixedDelayString = "${seatguard.booking.cleanup-interval-ms:5000}")
    @Transactional
    public int cleanupExpiredLocks() {
        List<Seat> expiredSeats = seatRepository.findExpiredLockedSeatsForCleanup(Instant.now());
        if (expiredSeats.isEmpty()) {
            return 0;
        }

        List<Long> seatIds = expiredSeats.stream().map(Seat::getId).toList();
        List<String> seatNumbers = expiredSeats.stream().map(Seat::getSeatNumber).toList();

        // 1. Ilgili koltuklarin bekleyen (PENDING) booking kayitlarini EXPIRED yap
        bookingRepository.updateStatusForSeats(seatIds, BookingStatus.PENDING, BookingStatus.EXPIRED);

        // 2. Koltuklari tekrar AVAILABLE durumuna dondur
        for (Seat seat : expiredSeats) {
            seat.setStatus(SeatStatus.AVAILABLE);
            seat.setLockedBy(null);
            seat.setLockedUntil(null);
        }
        seatRepository.saveAll(expiredSeats);

        log.info("Suresi dolan {} koltuk kilidi temizlendi ve AVAILABLE yapildi: {}",
                expiredSeats.size(), seatNumbers);
        return expiredSeats.size();
    }
}
