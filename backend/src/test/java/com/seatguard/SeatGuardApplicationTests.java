package com.seatguard;

import static org.assertj.core.api.Assertions.assertThat;

import com.seatguard.repository.EventRepository;
import com.seatguard.repository.SeatRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class SeatGuardApplicationTests {

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private SeatRepository seatRepository;

    @Test
    void contextLoadsAndSeedsInitialSeats() {
        assertThat(eventRepository.count()).isGreaterThanOrEqualTo(1);
        assertThat(seatRepository.count()).isGreaterThanOrEqualTo(40);
    }
}
