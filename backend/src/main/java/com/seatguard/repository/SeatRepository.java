package com.seatguard.repository;

import com.seatguard.domain.Seat;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SeatRepository extends JpaRepository<Seat, Long> {

    List<Seat> findByEventIdOrderByIdAsc(Long eventId);

    /**
     * SALON SIFIRLAMA ICIN DEADLOCK-FREE SIRALI SATIR KILIDI:
     * ORDER BY s.id ASC sayesinde coklu satir kilitleri her zaman ayni sirada alinir (Deadlock onlemi)
     * ve @Scheduled temizlik goreviyle ayni milisaniyede cakismaz.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Seat s WHERE s.event.id = :eventId ORDER BY s.id ASC")
    List<Seat> findByEventIdForUpdate(@Param("eventId") Long eventId);

    /**
     * PESSIMISTIC LOCKING: PostgreSQL'de "SELECT ... FROM seats WHERE id = ? FOR UPDATE" calistirir.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Seat s WHERE s.id = :id")
    Optional<Seat> findByIdForUpdate(@Param("id") Long id);

    /**
     * SURESI DOLAN KILITLERI BULMA (SKIP LOCKED):
     * Tam o milisaniyede odeme onayinda (confirmBooking) olan bir satir varsa bloklanmadan atlar (SKIP LOCKED),
     * suresi dolmus ve bosta kalan LOCKED koltuklari atomik olarak kilitler.
     */
    @Query(value = """
            SELECT * FROM seats
            WHERE status = 'LOCKED'
              AND locked_until IS NOT NULL
              AND locked_until < :now
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<Seat> findExpiredLockedSeatsForCleanup(@Param("now") Instant now);

    /**
     * NAIVE (KILITSIZ) MOD ICIN: @Version kontrolunu bilerek baypas eden ham UPDATE sorgusu.
     */
    @Modifying
    @Query(value = "UPDATE seats SET status = :status, locked_by = :lockedBy, locked_until = :lockedUntil WHERE id = :id",
            nativeQuery = true)
    int updateSeatNaive(
            @Param("id") Long id,
            @Param("status") String status,
            @Param("lockedBy") String lockedBy,
            @Param("lockedUntil") Instant lockedUntil
    );
}
