package com.seatguard.repository;

import com.seatguard.domain.Booking;
import com.seatguard.domain.BookingStatus;
import java.util.Collection;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    long countBySeatId(Long seatId);

    Optional<Booking> findFirstBySeatIdAndUserIdAndStatusOrderByCreatedAtDesc(
            Long seatId,
            String userId,
            BookingStatus status
    );

    @Query("SELECT b FROM Booking b JOIN FETCH b.seat WHERE b.idempotencyKey = :key")
    Optional<Booking> findByIdempotencyKeyWithSeat(@Param("key") String key);

    @Query("SELECT b FROM Booking b JOIN FETCH b.seat WHERE b.confirmIdempotencyKey = :key")
    Optional<Booking> findByConfirmIdempotencyKeyWithSeat(@Param("key") String key);

    @Modifying
    @Query("UPDATE Booking b SET b.status = :newStatus WHERE b.seat.id IN :seatIds AND b.status = :currentStatus")
    int updateStatusForSeats(
            @Param("seatIds") Collection<Long> seatIds,
            @Param("currentStatus") BookingStatus currentStatus,
            @Param("newStatus") BookingStatus newStatus
    );

    @Modifying
    @Query("DELETE FROM Booking b WHERE b.seat.id IN :seatIds")
    int deleteAllBySeatIds(@Param("seatIds") Collection<Long> seatIds);
}
