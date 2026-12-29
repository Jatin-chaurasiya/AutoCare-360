package com.instantmechanic.event;

import com.instantmechanic.dto.booking.BookingResponse;

import java.time.LocalDateTime;

public record BookingCompletedEvent(
        BookingResponse booking,
        String paymentStatus,
        LocalDateTime completedAt
) {
}
