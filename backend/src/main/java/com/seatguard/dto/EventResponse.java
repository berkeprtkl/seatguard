package com.seatguard.dto;

import com.seatguard.domain.Event;
import java.time.Instant;

public record EventResponse(
        Long id,
        String name,
        Instant eventDate
) {
    public static EventResponse from(Event event) {
        return new EventResponse(event.getId(), event.getName(), event.getEventDate());
    }
}
