package com.instantmechanic.event;

import com.instantmechanic.dto.booking.BookingResponse;

public record BookingApprovedEvent(
        BookingResponse booking,
        String paymentMethod,
        String paymentStatus
) {
}
