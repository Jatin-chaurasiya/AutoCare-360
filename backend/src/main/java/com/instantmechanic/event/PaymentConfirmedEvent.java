package com.instantmechanic.event;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record PaymentConfirmedEvent(
        String customerName,
        String customerEmail,
        String bookingCode,
        String vehicleName,
        String vehicleNumber,
        String serviceName,
        BigDecimal amount,
        String paymentMethod,
        String paymentStatus,
        String transactionId,
        LocalDateTime paidAt
) {
}
