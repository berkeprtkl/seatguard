package com.seatguard.controller;

import com.seatguard.domain.LockingStrategy;
import com.seatguard.dto.AttackSimulationResponse;
import com.seatguard.dto.BookingResponse;
import com.seatguard.dto.ConfirmBookingRequest;
import com.seatguard.dto.LockSeatRequest;
import com.seatguard.service.AttackSimulationService;
import com.seatguard.service.BookingService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/seats")
public class BookingController {

    private static final String IDEMPOTENCY_HEADER = "Idempotency-Key";

    private final BookingService bookingService;
    private final AttackSimulationService attackSimulationService;

    public BookingController(BookingService bookingService, AttackSimulationService attackSimulationService) {
        this.bookingService = bookingService;
        this.attackSimulationService = attackSimulationService;
    }

    @PostMapping("/{seatId}/lock")
    @ResponseStatus(HttpStatus.CREATED)
    public BookingResponse lockSeat(
            @PathVariable Long seatId,
            @RequestParam(defaultValue = "PESSIMISTIC") LockingStrategy strategy,
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody LockSeatRequest request
    ) {
        return bookingService.lockSeat(
                seatId, request.userId(), strategy, idempotencyKey, request.lockDurationSeconds());
    }

    @PostMapping("/{seatId}/lock-naive")
    @ResponseStatus(HttpStatus.CREATED)
    public BookingResponse lockSeatNaive(
            @PathVariable Long seatId,
            @Valid @RequestBody LockSeatRequest request
    ) {
        return bookingService.lockSeatNaive(seatId, request.userId());
    }

    @PostMapping("/{seatId}/lock-optimistic")
    @ResponseStatus(HttpStatus.CREATED)
    public BookingResponse lockSeatOptimistic(
            @PathVariable Long seatId,
            @Valid @RequestBody LockSeatRequest request
    ) {
        return bookingService.lockSeatOptimistic(seatId, request.userId());
    }

    @PostMapping("/{seatId}/lock-pessimistic")
    @ResponseStatus(HttpStatus.CREATED)
    public BookingResponse lockSeatPessimistic(
            @PathVariable Long seatId,
            @Valid @RequestBody LockSeatRequest request
    ) {
        return bookingService.lockSeatPessimistic(seatId, request.userId());
    }

    @PostMapping("/{seatId}/confirm")
    public BookingResponse confirmBooking(
            @PathVariable Long seatId,
            @RequestHeader(IDEMPOTENCY_HEADER) String idempotencyKey,
            @Valid @RequestBody ConfirmBookingRequest request
    ) {
        return bookingService.confirmBooking(seatId, request.userId(), idempotencyKey);
    }

    @PostMapping("/{seatId}/simulate-attack")
    public AttackSimulationResponse simulateAttack(
            @PathVariable Long seatId,
            @RequestParam(defaultValue = "50") int users,
            @RequestParam(defaultValue = "PESSIMISTIC") LockingStrategy strategy
    ) {
        return attackSimulationService.simulateConcurrentAttack(seatId, users, strategy);
    }
}
