package com.seatguard.config;

import com.seatguard.domain.Event;
import com.seatguard.domain.Seat;
import com.seatguard.repository.EventRepository;
import com.seatguard.repository.SeatRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class DataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final EventRepository eventRepository;
    private final SeatRepository seatRepository;

    public DataInitializer(EventRepository eventRepository, SeatRepository seatRepository) {
        this.eventRepository = eventRepository;
        this.seatRepository = seatRepository;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (eventRepository.count() > 0) {
            return;
        }

        Event event = eventRepository.save(
                new Event("Rock Fest Istanbul 2027 - VIP Sahne Onu", Instant.now().plus(30, ChronoUnit.DAYS))
        );

        String[] rows = {"A", "B", "C", "D", "E"};
        List<Seat> seats = new ArrayList<>();

        for (int r = 0; r < rows.length; r++) {
            // Ön sıralar daha yüksek fiyatlı (A: 1500 TL ... E: 700 TL)
            BigDecimal rowPrice = BigDecimal.valueOf(1500 - (r * 200L));
            for (int col = 1; col <= 8; col++) {
                String seatNumber = rows[r] + col;
                seats.add(new Seat(event, seatNumber, rowPrice));
            }
        }

        seatRepository.saveAll(seats);
        log.info("Baslangic verisi olusturuldu: Etkinlik='{}' (id={}), Toplam Koltuk={}",
                event.getName(), event.getId(), seats.size());
    }
}
