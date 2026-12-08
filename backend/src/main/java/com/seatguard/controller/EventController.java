package com.seatguard.controller;

import com.seatguard.dto.EventResponse;
import com.seatguard.dto.SeatResponse;
import com.seatguard.repository.EventRepository;
import com.seatguard.repository.SeatRepository;
import com.seatguard.service.AttackSimulationService;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/events")
public class EventController {

    private final EventRepository eventRepository;
    private final SeatRepository seatRepository;
    private final AttackSimulationService attackSimulationService;

    public EventController(
            EventRepository eventRepository,
            SeatRepository seatRepository,
            AttackSimulationService attackSimulationService
    ) {
        this.eventRepository = eventRepository;
        this.seatRepository = seatRepository;
        this.attackSimulationService = attackSimulationService;
    }

    @GetMapping
    public List<EventResponse> listEvents() {
        return eventRepository.findAll()
                .stream()
                .map(EventResponse::from)
                .toList();
    }

    @GetMapping("/{eventId}/seats")
    public List<SeatResponse> listSeats(@PathVariable Long eventId) {
        return seatRepository.findByEventIdOrderByIdAsc(eventId)
                .stream()
                .map(SeatResponse::from)
                .toList();
    }

    @PostMapping("/{eventId}/reset")
    public Map<String, Object> resetHall(@PathVariable Long eventId) {
        int resetCount = attackSimulationService.resetEventHall(eventId);
        return Map.of(
                "eventId", eventId,
                "resetSeats", resetCount,
                "message", "Salon basariyla sifirlandi; tum koltuklar AVAILABLE durumuna donduruldu."
        );
    }
}
