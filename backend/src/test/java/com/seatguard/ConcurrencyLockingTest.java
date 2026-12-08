package com.seatguard;

import static org.assertj.core.api.Assertions.assertThat;

import com.seatguard.domain.Event;
import com.seatguard.domain.LockingStrategy;
import com.seatguard.domain.Seat;
import com.seatguard.domain.SeatStatus;
import com.seatguard.exception.SeatUnavailableException;
import com.seatguard.repository.BookingRepository;
import com.seatguard.repository.EventRepository;
import com.seatguard.repository.SeatRepository;
import com.seatguard.service.BookingService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

@SpringBootTest
class ConcurrencyLockingTest {

    private static final Logger log = LoggerFactory.getLogger(ConcurrencyLockingTest.class);
    private static final int CONCURRENT_USERS = 50;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private SeatRepository seatRepository;

    @Autowired
    private BookingRepository bookingRepository;

    private Event experimentEvent;

    @BeforeEach
    void setUp() {
        experimentEvent = eventRepository.save(
                new Event("Locking Dogrulama Etkinligi", Instant.now().plus(14, ChronoUnit.DAYS))
        );
    }

    @AfterEach
    void tearDown() {
        if (experimentEvent != null && experimentEvent.getId() != null) {
            eventRepository.deleteById(experimentEvent.getId());
        }
    }

    @Test
    void optimisticLockingGuaranteesSingleWinnerAmong50ConcurrentUsers() throws InterruptedException {
        Seat seat = seatRepository.save(new Seat(experimentEvent, "OPT-1", BigDecimal.valueOf(1800)));
        run50UserAttackAndAssertSingleWinner(seat, LockingStrategy.OPTIMISTIC);
    }

    @Test
    void pessimisticLockingGuaranteesSingleWinnerAmong50ConcurrentUsers() throws InterruptedException {
        Seat seat = seatRepository.save(new Seat(experimentEvent, "PESS-1", BigDecimal.valueOf(1800)));
        run50UserAttackAndAssertSingleWinner(seat, LockingStrategy.PESSIMISTIC);
    }

    private void run50UserAttackAndAssertSingleWinner(Seat targetSeat, LockingStrategy strategy)
            throws InterruptedException {

        ExecutorService executor = Executors.newFixedThreadPool(CONCURRENT_USERS);

        CountDownLatch readyLatch = new CountDownLatch(CONCURRENT_USERS);
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(CONCURRENT_USERS);

        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger optimisticConflictCount = new AtomicInteger(0);
        AtomicInteger seatUnavailableCount = new AtomicInteger(0);
        AtomicInteger unexpectedErrorCount = new AtomicInteger(0);
        List<String> winningUsers = new CopyOnWriteArrayList<>();

        for (int i = 1; i <= CONCURRENT_USERS; i++) {
            final String userId = "user-" + i;
            executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startGate.await();
                    bookingService.lockSeat(targetSeat.getId(), userId, strategy);
                    successCount.incrementAndGet();
                    winningUsers.add(userId);
                } catch (ObjectOptimisticLockingFailureException ex) {
                    optimisticConflictCount.incrementAndGet();
                } catch (SeatUnavailableException ex) {
                    seatUnavailableCount.incrementAndGet();
                } catch (Exception ex) {
                    unexpectedErrorCount.incrementAndGet();
                    log.error("Beklenmeyen hata ({}): ", strategy, ex);
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        assertThat(readyLatch.await(10, TimeUnit.SECONDS)).isTrue();

        long startNanos = System.nanoTime();
        startGate.countDown();

        assertThat(doneLatch.await(30, TimeUnit.SECONDS)).isTrue();
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

        executor.shutdown();

        int totalRejected = optimisticConflictCount.get() + seatUnavailableCount.get();
        long dbBookingCount = bookingRepository.countBySeatId(targetSeat.getId());
        Seat finalSeat = seatRepository.findById(targetSeat.getId()).orElseThrow();

        log.info("================================================================");
        log.info("[{} LOCKING SONUCU] Toplam Sure: {} ms", strategy, elapsedMs);
        log.info("Hedef Koltuk                       : {} (id={})", targetSeat.getSeatNumber(), targetSeat.getId());
        log.info("Saldiran Kullanici                 : {}", CONCURRENT_USERS);
        log.info("Basarili Rezervasyon (Beklenen: 1) : {}", successCount.get());
        log.info("Toplam Reddedilen    (Beklenen: 49): {}", totalRejected);
        log.info("  -> @Version Cakismasi ile Red    : {}", optimisticConflictCount.get());
        log.info("  -> Koltuk LOCKED Gorup Red       : {}", seatUnavailableCount.get());
        log.info("DB bookings Tablosu Kayit Sayisi   : {}", dbBookingCount);
        log.info("Kazanan Tekil Kullanici            : {} (DB locked_by={}, version={})",
                winningUsers, finalSeat.getLockedBy(), finalSeat.getVersion());
        log.info("================================================================");

        assertThat(unexpectedErrorCount.get()).isZero();
        assertThat(successCount.get()).isEqualTo(1);
        assertThat(totalRejected).isEqualTo(CONCURRENT_USERS - 1);
        assertThat(dbBookingCount).isEqualTo(1L);
        assertThat(finalSeat.getStatus()).isEqualTo(SeatStatus.LOCKED);
        assertThat(finalSeat.getLockedBy()).isEqualTo(winningUsers.getFirst());
    }
}
