package com.seatguard;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.seatguard.domain.Event;
import com.seatguard.domain.Seat;
import com.seatguard.repository.EventRepository;
import com.seatguard.repository.SeatRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
class SecurityAndSimulationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private SeatRepository seatRepository;

    private Event testEvent;
    private Seat testSeat;

    @BeforeEach
    void setUp() {
        testEvent = eventRepository.save(
                new Event("Security Audit Event", Instant.now().plus(5, ChronoUnit.DAYS))
        );
        testSeat = seatRepository.save(new Seat(testEvent, "SEC-1", BigDecimal.valueOf(1000)));
    }

    @AfterEach
    void tearDown() {
        if (testEvent != null && testEvent.getId() != null) {
            eventRepository.deleteById(testEvent.getId());
        }
    }

    @Test
    void rejectsMaliciousOrOversizedUserIdAndOversizedIdempotencyKeyWith400() throws Exception {
        // XSS / gecersiz karakter iceren userId -> 400 Bad Request
        mockMvc.perform(post("/api/seats/{seatId}/lock", testSeat.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"<script>alert(1)</script>\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));

        // 100 karakteri asan Idempotency-Key -> 500 degil 400 Bad Request!
        String hugeKey = "k".repeat(150);
        mockMvc.perform(post("/api/seats/{seatId}/lock", testSeat.getId())
                        .header("Idempotency-Key", hugeKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"user-valid\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
    }

    @Test
    void simulateAttackAndResetHallEndpointsWorkEndToEnd() throws Exception {
        mockMvc.perform(post("/api/seats/{seatId}/simulate-attack", testSeat.getId())
                        .param("users", "20")
                        .param("strategy", "PESSIMISTIC"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.successCount").value(1))
                .andExpect(jsonPath("$.rejectedCount").value(19))
                .andExpect(jsonPath("$.doubleBookingDetected").value(false));

        mockMvc.perform(post("/api/events/{eventId}/reset", testEvent.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resetSeats").value(1));
    }
}
