package com.seatguard.service;

import com.seatguard.domain.LockingStrategy;
import com.seatguard.domain.Seat;
import com.seatguard.domain.SeatStatus;
import com.seatguard.dto.AttackSimulationResponse;
import com.seatguard.exception.ResourceNotFoundException;
import com.seatguard.exception.SeatUnavailableException;
import com.seatguard.repository.BookingRepository;
import com.seatguard.repository.SeatRepository;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AttackSimulationService {

    // Ayni anda birden fazla 50-thread saldirisi baslatilarak sunucu baglanti havuzunun tuketilmesini onler (DoS Guard)
    private final Semaphore simulationGuard = new Semaphore(1);

    private final BookingService bookingService;
    private final SeatRepository seatRepository;
    private final BookingRepository bookingRepository;

    public AttackSimulationService(
            BookingService bookingService,
            SeatRepository seatRepository,
            BookingRepository bookingRepository
    ) {
        this.bookingService = bookingService;
        this.seatRepository = seatRepository;
        this.bookingRepository = bookingRepository;
    }

    /**
     * DIKKAT: Bu metodun kendisi @Transactional DEGILDIR!
     * Cunku 50 ayri is parcaciginin her biri kendi bagimsiz veritabani transaction'ini acip yarismalidir.
     */
    public AttackSimulationResponse simulateConcurrentAttack(
            Long seatId,
            int concurrentUsers,
            LockingStrategy strategy
    ) {
        if (concurrentUsers < 2 || concurrentUsers > 200) {
            throw new IllegalArgumentException("Kullanici sayisi 2 ile 200 arasinda olmalidir");
        }

        if (!simulationGuard.tryAcquire()) {
            throw new SeatUnavailableException(
                    "Su an aktif bir eszamanli saldiri simulasyonu calisiyor; lutfen bitmesini bekleyin.");
        }

        try {
            Seat initialSeat = seatRepository.findById(seatId)
                    .orElseThrow(() -> new ResourceNotFoundException("Koltuk bulunamadi: " + seatId));

            ExecutorService executor = Executors.newFixedThreadPool(concurrentUsers);
            CountDownLatch readyLatch = new CountDownLatch(concurrentUsers);
            CountDownLatch startGate = new CountDownLatch(1);
            CountDownLatch doneLatch = new CountDownLatch(concurrentUsers);

            AtomicInteger successCount = new AtomicInteger(0);
            AtomicInteger optimisticConflictCount = new AtomicInteger(0);
            AtomicInteger seatUnavailableCount = new AtomicInteger(0);
            AtomicInteger otherErrorCount = new AtomicInteger(0);
            List<String> winningUsers = new CopyOnWriteArrayList<>();

            for (int i = 1; i <= concurrentUsers; i++) {
                final String attackerId = "attacker-" + i;
                executor.submit(() -> {
                    readyLatch.countDown();
                    try {
                        startGate.await();
                        bookingService.lockSeat(seatId, attackerId, strategy, null);
                        successCount.incrementAndGet();
                        winningUsers.add(attackerId);
                    } catch (ObjectOptimisticLockingFailureException ex) {
                        optimisticConflictCount.incrementAndGet();
                    } catch (SeatUnavailableException ex) {
                        seatUnavailableCount.incrementAndGet();
                    } catch (Exception ex) {
                        otherErrorCount.incrementAndGet();
                    } finally {
                        doneLatch.countDown();
                    }
                });
            }

            long elapsedMs;
            try {
                if (!readyLatch.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Simulasyon thread'leri hazirlanamadi");
                }
                long startNanos = System.nanoTime();
                // BARAJ KAPISINI AC: Tum kullanicilar ayni nanosaniyede koltuga saldirir!
                startGate.countDown();

                if (!doneLatch.await(30, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Simulasyon zaman asimina ugradi");
                }
                elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Simulasyon kesintiye ugradi", e);
            } finally {
                // Olasi bir erken hatada kapida bekleyen thread kalmamasi icin kapilari serbest birakip havuzu kapat
                startGate.countDown();
                executor.shutdownNow();
            }

            Seat finalSeat = seatRepository.findById(seatId).orElseThrow();
            long dbBookingCount = bookingRepository.countBySeatId(seatId);
            int rejectedCount = optimisticConflictCount.get() + seatUnavailableCount.get() + otherErrorCount.get();

            return new AttackSimulationResponse(
                    finalSeat.getId(),
                    initialSeat.getSeatNumber(),
                    strategy,
                    concurrentUsers,
                    successCount.get(),
                    rejectedCount,
                    optimisticConflictCount.get(),
                    seatUnavailableCount.get(),
                    otherErrorCount.get(),
                    dbBookingCount,
                    finalSeat.getStatus(),
                    finalSeat.getLockedBy(),
                    List.copyOf(winningUsers),
                    elapsedMs,
                    successCount.get() > 1
            );
        } finally {
            simulationGuard.release();
        }
    }

    @Transactional
    public int resetEventHall(Long eventId) {
        List<Seat> seats = seatRepository.findByEventIdForUpdate(eventId);
        if (seats.isEmpty()) {
            throw new ResourceNotFoundException("Etkinlik veya koltuk bulunamadi: " + eventId);
        }
        List<Long> seatIds = seats.stream().map(Seat::getId).toList();
        bookingRepository.deleteAllBySeatIds(seatIds);

        for (Seat seat : seats) {
            seat.setStatus(SeatStatus.AVAILABLE);
            seat.setLockedBy(null);
            seat.setLockedUntil(null);
        }
        seatRepository.saveAll(seats);
        return seats.size();
    }
}
