package com.instantmechanic.service;

import com.instantmechanic.entity.BookingSlot;
import com.instantmechanic.repository.BookingSlotRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;

@Service
@RequiredArgsConstructor
public class BookingSlotService {

    private final BookingSlotRepository bookingSlotRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void ensureSlotExists(LocalDate slotDate, LocalTime startTime) {
        if (bookingSlotRepository.findBySlotDateAndStartTime(slotDate, startTime).isPresent()) {
            return;
        }
        try {
            BookingSlot slot = BookingSlot.builder()
                    .slotDate(slotDate)
                    .startTime(startTime)
                    .endTime(startTime.plusHours(1))
                    .capacity(1)
                    .bookedCount(0)
                    .active(true)
                    .build();
            bookingSlotRepository.saveAndFlush(slot);
        } catch (DataIntegrityViolationException ignored) {
            // Concurrent transaction already created this (slotDate, startTime) slot.
        }
    }
}
