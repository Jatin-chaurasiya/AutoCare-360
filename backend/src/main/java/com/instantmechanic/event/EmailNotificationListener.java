package com.instantmechanic.event;

import com.instantmechanic.service.EmailService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
@Slf4j
public class EmailNotificationListener {

    private final EmailService emailService;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRegistrationSuccess(RegistrationSuccessEvent event) {
        try {
            emailService.sendRegistrationEmail(event.name(), event.email());
        } catch (Exception ex) {
            log.error("Unexpected error in registration email listener: {}", ex.getMessage());
        }
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBookingCreated(BookingCreatedEvent event) {
        try {
            emailService.sendBookingCreatedEmail(
                    event.booking(),
                    event.paymentMethod(),
                    event.paymentStatus()
            );
            emailService.sendAdminNewBookingEmail(
                    event.booking(),
                    event.paymentMethod(),
                    event.paymentStatus()
            );
        } catch (Exception ex) {
            log.error("Unexpected error in booking created email listener for {}: {}",
                    event.booking().getBookingCode(), ex.getMessage());
        }
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBookingApproved(BookingApprovedEvent event) {
        try {
            emailService.sendBookingApprovedEmail(
                    event.booking(),
                    event.paymentMethod(),
                    event.paymentStatus()
            );
        } catch (Exception ex) {
            log.error("Unexpected error in booking approved email listener for {}: {}",
                    event.booking().getBookingCode(), ex.getMessage());
        }
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBookingRejected(BookingRejectedEvent event) {
        try {
            emailService.sendBookingRejectedEmail(event.booking());
        } catch (Exception ex) {
            log.error("Unexpected error in booking rejected email listener for {}: {}",
                    event.booking().getBookingCode(), ex.getMessage());
        }
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBookingCompleted(BookingCompletedEvent event) {
        try {
            emailService.sendBookingCompletedEmail(
                    event.booking(),
                    event.paymentStatus(),
                    event.completedAt()
            );
        } catch (Exception ex) {
            log.error("Unexpected error in booking completed email listener for {}: {}",
                    event.booking().getBookingCode(), ex.getMessage());
        }
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPaymentConfirmed(PaymentConfirmedEvent event) {
        try {
            emailService.sendPaymentConfirmationEmail(event);
        } catch (Exception ex) {
            log.error("Unexpected error in payment confirmed email listener for {}: {}",
                    event.bookingCode(), ex.getMessage());
        }
    }
}
