package com.instantmechanic.event;

import com.instantmechanic.dto.booking.BookingResponse;

public record BookingRejectedEvent(
        BookingResponse booking
) {
}
