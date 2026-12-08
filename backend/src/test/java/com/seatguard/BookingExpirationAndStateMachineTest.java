package com.seatguard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.seatguard.domain.Booking;
import com.seatguard.domain.BookingStatus;
import com.seatguard.domain.Event;
import com.seatguard.domain.Seat;
import com.seatguard.domain.SeatStatus;
import com.seatguard.dto.BookingResponse;
import com.seatguard.exception.SeatUnavailableException;
import com.seatguard.repository.BookingRepository;
import com.seatguard.repository.EventRepository;
import com.seatguard.repository.SeatRepository;
import com.seatguard.service.BookingService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
        "seatguard.booking.lock-duration-seconds=1",
        "seatguard.booking.cleanup-interval-ms=250"
})
class BookingExpirationAndStateMachineTest {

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
                new Event("Expiration Test Etkinligi", Instant.now().plus(10, ChronoUnit.DAYS))
        );
    }

    @AfterEach
    void tearDown() {
        if (testEvent != null && testEvent.getId() != null) {
            eventRepository.deleteById(testEvent.getId());
        }
    }

    @Test
    void lockedSeatCanBeConfirmedByOwnerAndBlocksOtherUsers() {
        Seat seat = seatRepository.save(new Seat(testEvent, "EXP-1", BigDecimal.valueOf(1200)));

        BookingResponse locked = bookingService.lockSeatPessimistic(seat.getId(), "user-4");
        assertThat(locked.seatStatus()).isEqualTo(SeatStatus.LOCKED);
        assertThat(locked.bookingStatus()).isEqualTo(BookingStatus.PENDING);

        // user-99 ayni koltugu kilitlemeye veya onaylamaya calistiginda "baska bir kullanicinin sepetinde" hatasi alir
        assertThatThrownBy(() -> bookingService.lockSeatPessimistic(seat.getId(), "user-99"))
                .isInstanceOf(SeatUnavailableException.class)
                .hasMessageContaining("baska bir kullanicinin sepetinde");

        assertThatThrownBy(() -> bookingService.confirmBooking(seat.getId(), "user-99"))
                .isInstanceOf(SeatUnavailableException.class)
                .hasMessageContaining("baska bir kullanicinin sepetinde");

        // Koltugun sahibi user-4 odemeyi onaylar -> BOOKED + CONFIRMED
        BookingResponse confirmed = bookingService.confirmBooking(seat.getId(), "user-4");
        assertThat(confirmed.seatStatus()).isEqualTo(SeatStatus.BOOKED);
        assertThat(confirmed.bookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(confirmed.lockedUntil()).isNull();
    }

    @Test
    void expiredLockIsAutomaticallyFreedBySchedulerAndReclaimableByAnotherUser() throws InterruptedException {
        Seat seat = seatRepository.save(new Seat(testEvent, "EXP-2", BigDecimal.valueOf(1200)));

        // 1. user-4 koltugu kilitler (test ayarinda kilit suresi = 1 sn) ama odeme YAPMAZ
        BookingResponse initialLock = bookingService.lockSeatPessimistic(seat.getId(), "user-4");
        assertThat(initialLock.seatStatus()).isEqualTo(SeatStatus.LOCKED);

        // 2. Kilit suresinin dolmasini (1 sn) ve @Scheduled gorevinin (250 ms periyotlu) calismasini bekle
        Thread.sleep(1600);

        // 3. Koltuk otomatik olarak AVAILABLE durumuna donmus, user-4'un booking kaydi EXPIRED olmus olmali!
        Seat freedSeat = seatRepository.findById(seat.getId()).orElseThrow();
        assertThat(freedSeat.getStatus()).isEqualTo(SeatStatus.AVAILABLE);
        assertThat(freedSeat.getLockedBy()).isNull();
        assertThat(freedSeat.getLockedUntil()).isNull();

        Booking expiredBooking = bookingRepository.findById(initialLock.bookingId()).orElseThrow();
        assertThat(expiredBooking.getStatus()).isEqualTo(BookingStatus.EXPIRED);

        // 4. user-4 cok gec kalip simdi odemeyi onaylamaya calisirsa reddedilir!
        assertThatThrownBy(() -> bookingService.confirmBooking(seat.getId(), "user-4"))
                .isInstanceOf(SeatUnavailableException.class)
                .hasMessageContaining("serbest birakildi");

        // 5. Artik user-99 bosa cikan koltugu kilitleyip satin alabilir!
        bookingService.lockSeatPessimistic(seat.getId(), "user-99");
        BookingResponse user99Confirmed = bookingService.confirmBooking(seat.getId(), "user-99");

        assertThat(user99Confirmed.seatStatus()).isEqualTo(SeatStatus.BOOKED);
        assertThat(user99Confirmed.bookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(user99Confirmed.userId()).isEqualTo("user-99");
    }
}
