package com.seatguard;

import static org.assertj.core.api.Assertions.assertThat;

import com.seatguard.domain.Event;
import com.seatguard.domain.Seat;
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

@SpringBootTest
class DoubleBookingExperimentTest {

    private static final Logger log = LoggerFactory.getLogger(DoubleBookingExperimentTest.class);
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
    private Seat targetSeat;

    @BeforeEach
    void setUp() {
        // DIKKAT: Test metoduna @Transactional KOYMUYORUZ!
        // Cunku ExecutorService icindeki 50 ayri thread kendi DB baglantilarini acar;
        // eger ana test thread'i COMMIT etmezse diger thread'ler bu koltugu veritabaninda goremez.
        experimentEvent = eventRepository.save(
                new Event("Concurrency Deney Etkinligi", Instant.now().plus(7, ChronoUnit.DAYS))
        );
        targetSeat = seatRepository.save(
                new Seat(experimentEvent, "VIP-1", BigDecimal.valueOf(2000))
        );
    }

    @AfterEach
    void tearDown() {
        if (experimentEvent != null && experimentEvent.getId() != null) {
            // ON DELETE CASCADE sayesinde deney koltugu ve booking kayitlari temizlenir
            eventRepository.deleteById(experimentEvent.getId());
        }
    }

    @Test
    void naiveLockingCausesSevereDoubleBookingUnder50ConcurrentRequests() throws InterruptedException {
        ExecutorService executor = Executors.newFixedThreadPool(CONCURRENT_USERS);

        CountDownLatch readyLatch = new CountDownLatch(CONCURRENT_USERS);
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(CONCURRENT_USERS);

        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger rejectedCount = new AtomicInteger(0);
        List<String> winningUsers = new CopyOnWriteArrayList<>();

        for (int i = 1; i <= CONCURRENT_USERS; i++) {
            final String userId = "user-" + i;
            executor.submit(() -> {
                readyLatch.countDown(); // 1. Thread baslangic cizgisinde hazir
                try {
                    startGate.await();  // 2. Baraj kapisi acilana kadar bekle
                    bookingService.lockSeatNaive(targetSeat.getId(), userId);
                    successCount.incrementAndGet();
                    winningUsers.add(userId);
                } catch (Exception ex) {
                    rejectedCount.incrementAndGet();
                } finally {
                    doneLatch.countDown(); // 3. Islem tamamlandi
                }
            });
        }

        // 50 thread'in tamami uyanip startGate onunde dizilene kadar bekle
        assertThat(readyLatch.await(10, TimeUnit.SECONDS)).isTrue();

        long startNanos = System.nanoTime();
        // BARAJ KAPISINI AC: 50 kullanici ayni nanosaniyede ayni koltuga saldiriyor!
        startGate.countDown();

        assertThat(doneLatch.await(30, TimeUnit.SECONDS)).isTrue();
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);

        executor.shutdown();

        long dbBookingCount = bookingRepository.countBySeatId(targetSeat.getId());
        Seat finalSeatState = seatRepository.findById(targetSeat.getId()).orElseThrow();

        log.warn("================================================================");
        log.warn("[NAIVE / KILITSIZ DENEY SONUCU] Toplam Sure: {} ms", elapsedMs);
        log.warn("Hedef Koltuk          : {} (id={})", targetSeat.getSeatNumber(), targetSeat.getId());
        log.warn("Saldiran Kullanici    : {}", CONCURRENT_USERS);
        log.warn("Basarili Rezervasyon  : {}  <-- CIFT SATIS FELAKETI! (Beklenen: 1)", successCount.get());
        log.warn("Reddedilen Istek      : {}", rejectedCount.get());
        log.warn("DB bookings Tablosu   : {} ayri bilet kaydi olustu!", dbBookingCount);
        log.warn("Koltukta Kalan Son Kisi (Lost Update): {}", finalSeatState.getLockedBy());
        log.warn("Bilet Kesilen Kullanicilar: {}", winningUsers);
        log.warn("================================================================");

        // Kanit: Kilitsiz yapida ayni koltuk 1'den COK FAZLA kisiye ayni anda satildi!
        assertThat(successCount.get()).isGreaterThan(1);
        assertThat(dbBookingCount).isEqualTo(successCount.get());
    }
}
