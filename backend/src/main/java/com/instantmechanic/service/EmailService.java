package com.instantmechanic.service;

import com.instantmechanic.dto.booking.BookingResponse;
import com.instantmechanic.event.PaymentConfirmedEvent;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailService {

    private static final DateTimeFormatter DATE_TIME_FMT =
            DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a");

    private final JavaMailSender mailSender;
    private final TemplateEngine templateEngine;

    @Value("${app.mail.enabled:true}")
    private boolean mailEnabled;

    @Value("${spring.mail.username:}")
    private String fromEmail;

    @Value("${spring.mail.password:}")
    private String mailPassword;

    @Value("${app.mail.admin-email:}")
    private String adminEmail;

    public void sendRegistrationEmail(String name, String email) {
        Context context = new Context();
        context.setVariable("customerName", name);
        context.setVariable("customerEmail", email);

        String html = templateEngine.process("email/registration", context);
        sendHtmlEmail(email, "Welcome to AutoCare 360 — Registration Successful", html);
    }

    public void sendBookingCreatedEmail(
            BookingResponse booking,
            String paymentMethod,
            String paymentStatus
    ) {
        Context context = buildBookingContext(booking);
        context.setVariable("paymentMethod", paymentMethod != null ? paymentMethod : "To be selected");
        context.setVariable("paymentStatus", paymentStatus != null ? paymentStatus : "PENDING");
        context.setVariable("createdAt", LocalDateTime.now().format(DATE_TIME_FMT));

        String html = templateEngine.process("email/booking-created", context);
        sendHtmlEmail(
                booking.getCustomerEmail(),
                "AutoCare 360 — Booking Received (" + booking.getBookingCode() + ")",
                html
        );
    }

    public void sendAdminNewBookingEmail(
            BookingResponse booking,
            String paymentMethod,
            String paymentStatus
    ) {
        if (adminEmail == null || adminEmail.isBlank()) {
            log.debug("Admin email not configured; skipping new booking admin alert for {}", booking.getBookingCode());
            return;
        }
        Context context = buildBookingContext(booking);
        context.setVariable("paymentMethod", paymentMethod != null ? paymentMethod : "Not Selected");
        context.setVariable("paymentStatus", paymentStatus != null ? paymentStatus : "PENDING");
        context.setVariable("createdBy", booking.getCreatedBy());

        String html = templateEngine.process("email/booking-created-admin", context);
        sendHtmlEmail(
                adminEmail,
                "New Service Booking Alert — " + booking.getBookingCode(),
                html
        );
    }

    public void sendBookingApprovedEmail(
            BookingResponse booking,
            String paymentMethod,
            String paymentStatus
    ) {
        Context context = buildBookingContext(booking);
        context.setVariable("paymentMethod", paymentMethod != null ? paymentMethod : "Not Selected");
        context.setVariable("paymentStatus", paymentStatus != null ? paymentStatus : "PENDING");

        String html = templateEngine.process("email/booking-approved", context);
        sendHtmlEmail(
                booking.getCustomerEmail(),
                "AutoCare 360 — Booking Approved & Mechanic Assigned (" + booking.getBookingCode() + ")",
                html
        );
    }

    public void sendBookingRejectedEmail(BookingResponse booking) {
        Context context = buildBookingContext(booking);
        context.setVariable("rejectionReason", booking.getRejectionReason());

        String html = templateEngine.process("email/booking-rejected", context);
        sendHtmlEmail(
                booking.getCustomerEmail(),
                "AutoCare 360 — Booking Update (" + booking.getBookingCode() + ")",
                html
        );
    }

    public void sendBookingCompletedEmail(
            BookingResponse booking,
            String paymentStatus,
            LocalDateTime completedAt
    ) {
        Context context = buildBookingContext(booking);
        context.setVariable("paymentStatus", paymentStatus != null ? paymentStatus : "UNPAID");
        context.setVariable(
                "completedAt",
                (completedAt != null ? completedAt : LocalDateTime.now()).format(DATE_TIME_FMT)
        );

        String html = templateEngine.process("email/booking-completed", context);
        sendHtmlEmail(
                booking.getCustomerEmail(),
                "AutoCare 360 — Service Completed (" + booking.getBookingCode() + ")",
                html
        );
    }

    public void sendPaymentConfirmationEmail(PaymentConfirmedEvent event) {
        Context context = new Context();
        context.setVariable("customerName", event.customerName());
        context.setVariable("bookingCode", event.bookingCode());
        context.setVariable("vehicleName", event.vehicleName());
        context.setVariable("vehicleNumber", event.vehicleNumber());
        context.setVariable("serviceName", event.serviceName());
        context.setVariable("amount", event.amount());
        context.setVariable("paymentMethod", event.paymentMethod());
        context.setVariable("paymentStatus", event.paymentStatus());
        context.setVariable("transactionId", event.transactionId() != null ? event.transactionId() : "Cash Receipt");
        context.setVariable(
                "paidAt",
                (event.paidAt() != null ? event.paidAt() : LocalDateTime.now()).format(DATE_TIME_FMT)
        );

        String html = templateEngine.process("email/payment-confirmed", context);
        sendHtmlEmail(
                event.customerEmail(),
                "AutoCare 360 — Payment Confirmed (" + event.bookingCode() + ")",
                html
        );
    }

    private Context buildBookingContext(BookingResponse booking) {
        Context context = new Context();
        context.setVariable("customerName", booking.getCustomerName());
        context.setVariable("customerEmail", booking.getCustomerEmail());
        context.setVariable("bookingCode", booking.getBookingCode());
        context.setVariable("vehicleName", booking.getVehicleName());
        context.setVariable("vehicleNumber", booking.getVehicleNumber());
        context.setVariable("serviceName", booking.getServiceName());
        context.setVariable("mechanicName", booking.getMechanicName());
        context.setVariable("bookingDate", booking.getBookingDate());
        context.setVariable("bookingTime", booking.getBookingTime());
        context.setVariable("amount", booking.getAmount());
        context.setVariable("status", booking.getStatus());
        return context;
    }

    private void sendHtmlEmail(String to, String subject, String htmlContent) {
        if (!mailEnabled) {
            log.debug("Mail sending is disabled (app.mail.enabled=false); skipping subject={}", subject);
            return;
        }
        if (fromEmail == null || fromEmail.isBlank() || mailPassword == null || mailPassword.isBlank()) {
            log.warn("Gmail SMTP credentials are not configured (MAIL_USERNAME / MAIL_PASSWORD); skipping email subject={}", subject);
            return;
        }
        if (to == null || to.isBlank()) {
            log.warn("Recipient email is blank; skipping email subject={}", subject);
            return;
        }

        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(
                    message,
                    MimeMessageHelper.MULTIPART_MODE_MIXED_RELATED,
                    StandardCharsets.UTF_8.name()
            );
            helper.setFrom(fromEmail);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(htmlContent, true);
            mailSender.send(message);
            log.info("Email sent successfully: subject={}", subject);
        } catch (MessagingException | RuntimeException ex) {
            log.error("Failed to send email subject={} reason={}", subject, ex.getMessage());
        }
    }
}
