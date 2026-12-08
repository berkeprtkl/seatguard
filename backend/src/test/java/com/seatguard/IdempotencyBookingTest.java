package com.seatguard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.seatguard.domain.Event;
import com.seatguard.domain.Seat;
import com.seatguard.dto.BookingResponse;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class IdempotencyBookingTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private SeatRepository seatRepository;

    @Autowired
    private BookingRepository bookingRepository;

    private Event testEvent;

    @BeforeEach
    void setUp() {
        testEvent = eventRepository.save(
                new Event("Idempotency Test Etkinligi", Instant.now().plus(20, ChronoUnit.DAYS))
        );
    }

    @AfterEach
    void tearDown() {
        if (testEvent != null && testEvent.getId() != null) {
            eventRepository.deleteById(testEvent.getId());
        }
    }

    @Test
    void repeatedConfirmHttpRequestsWithSameIdempotencyKeyReturnSameTicketWithout409() throws Exception {
        Seat seatA1 = seatRepository.save(new Seat(testEvent, "IDM-1", BigDecimal.valueOf(1500)));
        Seat seatB5 = seatRepository.save(new Seat(testEvent, "IDM-2", BigDecimal.valueOf(1500)));

        BookingResponse locked = bookingService.lockSeatPessimistic(seatA1.getId(), "user-7");
        String paymentKey = "pay-idem-key-001";

        // 1. Odeme onayi istegi -> 200 OK ve CONFIRMED
        mockMvc.perform(post("/api/seats/{seatId}/confirm", seatA1.getId())
                        .header("Idempotency-Key", paymentKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"user-7\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingId").value(locked.bookingId()))
                .andExpect(jsonPath("$.seatStatus").value("BOOKED"))
                .andExpect(jsonPath("$.bookingStatus").value("CONFIRMED"));

        // 2. Ag kopmasi / cift tiklama: Birebir AYNI Idempotency-Key ile 2. ve 3. istek ->
        // 409 Conflict DEGIL, yine 200 OK ve birebir ayni bookingId donmeli!
        for (int attempt = 2; attempt <= 3; attempt++) {
            mockMvc.perform(post("/api/seats/{seatId}/confirm", seatA1.getId())
                            .header("Idempotency-Key", paymentKey)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"userId\":\"user-7\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.bookingId").value(locked.bookingId()))
                    .andExpect(jsonPath("$.seatStatus").value("BOOKED"))
                    .andExpect(jsonPath("$.bookingStatus").value("CONFIRMED"));
        }

        // Veritabaninda hala tek bir bilet kaydi var!
        assertThat(bookingRepository.countBySeatId(seatA1.getId())).isEqualTo(1L);

        // 3. Ayni Idempotency-Key FARKLI bir koltuk (IDM-2) icin kullanilirsa -> 422 Unprocessable Entity!
        bookingService.lockSeatPessimistic(seatB5.getId(), "user-7");
        mockMvc.perform(post("/api/seats/{seatId}/confirm", seatB5.getId())
                        .header("Idempotency-Key", paymentKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"user-7\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("IDEMPOTENCY_KEY_MISUSE"));

        // 4. Idempotency-Key basligi hic gonderilmezse -> 400 Bad Request
        mockMvc.perform(post("/api/seats/{seatId}/confirm", seatB5.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"user-7\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void tenSimultaneousConfirmClicksWithSameIdempotencyKeyAllReceiveSuccessResponse() throws InterruptedException {
        Seat seat = seatRepository.save(new Seat(testEvent, "IDM-RACE", BigDecimal.valueOf(1500)));
        BookingResponse locked = bookingService.lockSeatPessimistic(seat.getId(), "user-42");

        int duplicateClicks = 10;
        String sharedKey = "pay-simultaneous-click-key";
        ExecutorService executor = Executors.newFixedThreadPool(duplicateClicks);

        CountDownLatch readyLatch = new CountDownLatch(duplicateClicks);
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(duplicateClicks);

        List<Long> returnedBookingIds = new CopyOnWriteArrayList<>();
        AtomicInteger errorCount = new AtomicInteger(0);

        for (int i = 0; i < duplicateClicks; i++) {
            executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startGate.await();
                    BookingResponse resp = bookingService.confirmBooking(seat.getId(), "user-42", sharedKey);
                    returnedBookingIds.add(resp.bookingId());
                } catch (Exception ex) {
                    errorCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        assertThat(readyLatch.await(5, TimeUnit.SECONDS)).isTrue();
        startGate.countDown();
        assertThat(doneLatch.await(10, TimeUnit.SECONDS)).isTrue();
        executor.shutdown();

        // 10 eszamanli cift tiklamanin 10'u da hata almadan ayni bilet ID'sini aldi ve sadece 1 bilet kesildi!
        assertThat(errorCount.get()).isZero();
        assertThat(returnedBookingIds).hasSize(duplicateClicks);
        assertThat(returnedBookingIds).containsOnly(locked.bookingId());
        assertThat(bookingRepository.countBySeatId(seat.getId())).isEqualTo(1L);
    }
}
