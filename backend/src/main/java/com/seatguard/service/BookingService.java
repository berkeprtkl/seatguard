package com.seatguard.service;

import com.seatguard.domain.Booking;
import com.seatguard.domain.BookingStatus;
import com.seatguard.domain.LockingStrategy;
import com.seatguard.domain.Seat;
import com.seatguard.domain.SeatStatus;
import com.seatguard.dto.BookingResponse;
import com.seatguard.exception.IdempotencyConflictException;
import com.seatguard.exception.ResourceNotFoundException;
import com.seatguard.exception.SeatUnavailableException;
import com.seatguard.repository.BookingRepository;
import com.seatguard.repository.SeatRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BookingService {

    private final SeatRepository seatRepository;
    private final BookingRepository bookingRepository;
    private final Duration lockDuration;

    public BookingService(
            SeatRepository seatRepository,
            BookingRepository bookingRepository,
            @Value("${seatguard.booking.lock-duration-seconds:300}") long lockDurationSeconds
    ) {
        this.seatRepository = seatRepository;
        this.bookingRepository = bookingRepository;
        this.lockDuration = Duration.ofSeconds(lockDurationSeconds);
    }

    @Transactional
    public BookingResponse lockSeat(Long seatId, String userId, LockingStrategy strategy) {
        return lockSeat(seatId, userId, strategy, null);
    }

    /**
     * DIKKAT (Spring AOP Proxy Kurali): Yonlendirici metodun kendisi de @Transactional olmalidir.
     * Ayrica Idempotency-Key verilmisse mukerrer koltuk kilitleme isteklerini ayni yanitla karsilar.
     */
    @Transactional
    public BookingResponse lockSeat(Long seatId, String userId, LockingStrategy strategy, String idempotencyKey) {
        return lockSeat(seatId, userId, strategy, idempotencyKey, null);
    }

    @Transactional
    public BookingResponse lockSeat(
            Long seatId,
            String userId,
            LockingStrategy strategy,
            String idempotencyKey,
            Long customLockDurationSeconds
    ) {
        String normalizedKey = normalizeKey(idempotencyKey);
        if (normalizedKey != null) {
            Optional<BookingResponse> cached = findExistingLockByIdempotencyKey(normalizedKey, seatId, userId);
            if (cached.isPresent()) {
                return cached.get();
            }
        }

        Duration effectiveDuration = (customLockDurationSeconds != null && customLockDurationSeconds > 0)
                ? Duration.ofSeconds(customLockDurationSeconds)
                : lockDuration;

        String effectiveKey = normalizedKey != null ? normalizedKey : UUID.randomUUID().toString();
        return switch (strategy) {
            case NAIVE -> lockSeatNaiveInternal(seatId, userId, effectiveKey, effectiveDuration);
            case OPTIMISTIC -> lockSeatOptimisticInternal(seatId, userId, effectiveKey, effectiveDuration);
            case PESSIMISTIC -> lockSeatPessimisticInternal(
                    seatId, userId, effectiveKey, normalizedKey != null, effectiveDuration);
        };
    }

    @Transactional
    public BookingResponse lockSeatNaive(Long seatId, String userId) {
        return lockSeatNaiveInternal(seatId, userId, UUID.randomUUID().toString(), lockDuration);
    }

    @Transactional
    public BookingResponse lockSeatOptimistic(Long seatId, String userId) {
        return lockSeatOptimisticInternal(seatId, userId, UUID.randomUUID().toString(), lockDuration);
    }

    @Transactional
    public BookingResponse lockSeatPessimistic(Long seatId, String userId) {
        return lockSeatPessimisticInternal(seatId, userId, UUID.randomUUID().toString(), false, lockDuration);
    }

    private BookingResponse lockSeatNaiveInternal(
            Long seatId,
            String userId,
            String idempotencyKey,
            Duration duration
    ) {
        Seat seat = seatRepository.findById(seatId)
                .orElseThrow(() -> new ResourceNotFoundException("Koltuk bulunamadi: " + seatId));

        ensureSeatIsAvailable(seat);
        simulateProcessingDelay(10);

        Instant lockedUntil = Instant.now().plus(duration);
        seatRepository.updateSeatNaive(seatId, SeatStatus.LOCKED.name(), userId, lockedUntil);

        Booking booking = bookingRepository.save(
                new Booking(seat, userId, BookingStatus.PENDING, idempotencyKey)
        );

        return new BookingResponse(
                booking.getId(),
                seat.getId(),
                seat.getSeatNumber(),
                booking.getUserId(),
                SeatStatus.LOCKED,
                booking.getStatus(),
                lockedUntil
        );
    }

    private BookingResponse lockSeatOptimisticInternal(
            Long seatId,
            String userId,
            String idempotencyKey,
            Duration duration
    ) {
        Seat seat = seatRepository.findById(seatId)
                .orElseThrow(() -> new ResourceNotFoundException("Koltuk bulunamadi: " + seatId));

        ensureSeatIsAvailable(seat);
        simulateProcessingDelay(10);

        seat.setStatus(SeatStatus.LOCKED);
        seat.setLockedBy(userId);
        seat.setLockedUntil(Instant.now().plus(duration));

        seatRepository.saveAndFlush(seat);

        Booking booking = bookingRepository.save(
                new Booking(seat, userId, BookingStatus.PENDING, idempotencyKey)
        );

        return BookingResponse.from(booking, seat);
    }

    private BookingResponse lockSeatPessimisticInternal(
            Long seatId,
            String userId,
            String idempotencyKey,
            boolean checkIdempotencyAfterLock,
            Duration duration
    ) {
        Seat seat = seatRepository.findByIdForUpdate(seatId)
                .orElseThrow(() -> new ResourceNotFoundException("Koltuk bulunamadi: " + seatId));

        // Double-Checked Idempotency: Ayni milisaniyede ayni Idempotency-Key ile gelen 2. istek
        // satir kilidinden ciktiginda 1. istegin olusturdugu kaydi gorur ve 409 yerine 201/200 doner!
        if (checkIdempotencyAfterLock) {
            Optional<BookingResponse> cached = findExistingLockByIdempotencyKey(idempotencyKey, seatId, userId);
            if (cached.isPresent()) {
                return cached.get();
            }
        }

        ensureSeatIsAvailable(seat);
        simulateProcessingDelay(10);

        seat.setStatus(SeatStatus.LOCKED);
        seat.setLockedBy(userId);
        seat.setLockedUntil(Instant.now().plus(duration));
        seatRepository.save(seat);

        Booking booking = bookingRepository.save(
                new Booking(seat, userId, BookingStatus.PENDING, idempotencyKey)
        );

        return BookingResponse.from(booking, seat);
    }

    @Transactional
    public BookingResponse confirmBooking(Long seatId, String userId) {
        return confirmBooking(seatId, userId, UUID.randomUUID().toString());
    }

    /**
     * ASAMA 4 & 5 - IDEMPOTENT ODEME ONAYI (LOCKED -> BOOKED).
     * 1. On kontrol: Bu Idempotency-Key daha once islendi mi?
     * 2. Satir kilidi (SELECT ... FOR UPDATE): Koltugu kilitle.
     * 3. Kilit sonrasi tekrar kontrol (Double-Checked Idempotency): Ayni milisaniyede gelen cift tiklamada
     *    ikinci thread kilidi devraldiginda ilk thread'in sonucunu doner, "zaten satilmis" hatasi firlatmaz!
     */
    @Transactional
    public BookingResponse confirmBooking(Long seatId, String userId, String idempotencyKey) {
        String normalizedKey = normalizeKey(idempotencyKey);
        if (normalizedKey == null) {
            throw new IllegalArgumentException("Idempotency-Key bos olamaz");
        }

        // 1. Hizli on kontrol (kilit almadan)
        Optional<BookingResponse> existingBeforeLock =
                findExistingConfirmationByIdempotencyKey(normalizedKey, seatId, userId);
        if (existingBeforeLock.isPresent()) {
            return existingBeforeLock.get();
        }

        // 2. Satir kilidini al
        Seat seat = seatRepository.findByIdForUpdate(seatId)
                .orElseThrow(() -> new ResourceNotFoundException("Koltuk bulunamadi: " + seatId));

        // 3. Kilit altinda ikinci kontrol (ayni milisaniyedeki cift tiklamalari yakalar)
        Optional<BookingResponse> existingAfterLock =
                findExistingConfirmationByIdempotencyKey(normalizedKey, seatId, userId);
        if (existingAfterLock.isPresent()) {
            return existingAfterLock.get();
        }

        if (seat.getStatus() == SeatStatus.BOOKED) {
            throw new SeatUnavailableException("Bu koltuk zaten satilmis: " + seat.getSeatNumber());
        }

        if (seat.getStatus() != SeatStatus.LOCKED) {
            throw new SeatUnavailableException(
                    "Koltuk kilidi bulunamadi veya suresi doldugu icin serbest birakildi: " + seat.getSeatNumber());
        }

        if (!userId.equals(seat.getLockedBy())) {
            throw new SeatUnavailableException(
                    "Bu koltuk su an baska bir kullanicinin sepetinde: " + seat.getSeatNumber());
        }

        Booking booking = bookingRepository
                .findFirstBySeatIdAndUserIdAndStatusOrderByCreatedAtDesc(seatId, userId, BookingStatus.PENDING)
                .orElseThrow(() -> new SeatUnavailableException("Aktif bekleyen rezervasyon kaydi bulunamadi"));

        seat.setStatus(SeatStatus.BOOKED);
        seat.setLockedUntil(null);
        seatRepository.save(seat);

        booking.setStatus(BookingStatus.CONFIRMED);
        booking.setConfirmIdempotencyKey(normalizedKey);
        booking.setConfirmedAt(Instant.now());
        bookingRepository.saveAndFlush(booking);

        return BookingResponse.from(booking, seat);
    }

    private Optional<BookingResponse> findExistingLockByIdempotencyKey(
            String idempotencyKey,
            Long expectedSeatId,
            String expectedUserId
    ) {
        return bookingRepository.findByIdempotencyKeyWithSeat(idempotencyKey)
                .map(existing -> {
                    validateIdempotencyParameters(existing, expectedSeatId, expectedUserId, idempotencyKey);
                    return BookingResponse.from(existing, existing.getSeat());
                });
    }

    private Optional<BookingResponse> findExistingConfirmationByIdempotencyKey(
            String idempotencyKey,
            Long expectedSeatId,
            String expectedUserId
    ) {
        return bookingRepository.findByConfirmIdempotencyKeyWithSeat(idempotencyKey)
                .map(existing -> {
                    validateIdempotencyParameters(existing, expectedSeatId, expectedUserId, idempotencyKey);
                    return BookingResponse.from(existing, existing.getSeat());
                });
    }

    private void validateIdempotencyParameters(
            Booking existing,
            Long expectedSeatId,
            String expectedUserId,
            String idempotencyKey
    ) {
        if (!existing.getSeat().getId().equals(expectedSeatId)
                || !existing.getUserId().equals(expectedUserId)) {
            throw new IdempotencyConflictException(
                    "Idempotency-Key daha once farkli bir koltuk veya kullanici islemi icin kullanilmis: "
                            + idempotencyKey);
        }
    }

    private String normalizeKey(String key) {
        if (key == null) {
            return null;
        }
        String trimmed = key.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > 100) {
            throw new IllegalArgumentException("Idempotency-Key en fazla 100 karakter olabilir");
        }
        return trimmed;
    }

    private void ensureSeatIsAvailable(Seat seat) {
        if (seat.getStatus() == SeatStatus.LOCKED) {
            throw new SeatUnavailableException(
                    "Bu koltuk su an baska bir kullanicinin sepetinde: " + seat.getSeatNumber());
        }
        if (seat.getStatus() == SeatStatus.BOOKED) {
            throw new SeatUnavailableException("Bu koltuk satilmis: " + seat.getSeatNumber());
        }
    }

    private void simulateProcessingDelay(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Islem kesintiye ugradi", e);
        }
    }
}
