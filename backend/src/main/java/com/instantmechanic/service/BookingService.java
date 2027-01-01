package com.instantmechanic.service;

import com.instantmechanic.dto.booking.*;

import com.instantmechanic.entity.Booking;
import com.instantmechanic.entity.BookingSlot;
import com.instantmechanic.entity.Customer;
import com.instantmechanic.entity.IdempotencyRecord;
import com.instantmechanic.entity.Mechanic;
import com.instantmechanic.entity.Vehicle;
import com.instantmechanic.entity.Service;
import com.instantmechanic.entity.Payment;

import com.instantmechanic.enums.BookingCreatedBy;
import com.instantmechanic.enums.BookingStatus;
import com.instantmechanic.enums.MechanicStatus;

import com.instantmechanic.enums.PaymentStatus;
import com.instantmechanic.event.BookingApprovedEvent;
import com.instantmechanic.event.BookingCompletedEvent;
import com.instantmechanic.event.BookingCreatedEvent;
import com.instantmechanic.event.BookingRejectedEvent;
import com.instantmechanic.exception.BadRequestException;
import com.instantmechanic.exception.ResourceNotFoundException;
import com.instantmechanic.exception.SlotUnavailableException;

import com.instantmechanic.repository.*;

import lombok.RequiredArgsConstructor;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@org.springframework.stereotype.Service
@RequiredArgsConstructor
public class BookingService {

    private final BookingRepository bookingRepository;
    private final CustomerRepository customerRepository;
    private final VehicleRepository vehicleRepository;
    private final ServiceRepository serviceRepository;
    private final MechanicRepository mechanicRepository;
    private final PaymentService paymentService;
    private final PaymentRepository paymentRepository;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final BookingSlotRepository bookingSlotRepository;
    private final BookingSlotService bookingSlotService;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(readOnly = true)
    public BookingPageResponse getBookings(
            int page,
            int size,
            String keyword,
            BookingStatus status,
            String category,
            String sortBy,
            String sortOrder
    ) {

        if (page < 0) {
            page = 0;
        }

        if (size <= 0) {
            size = 10;
        }
        // Safe sorting
        String sortField =
                resolveSortField(sortBy);

        Sort.Direction direction =
                resolveSortDirection(sortOrder);

        Pageable pageable =
                PageRequest.of(
                        page,
                        size,
                        Sort.by(
                                direction,
                                sortField
                        )
                );
        // Booking data
        Page<Booking> bookingPage;

        boolean hasKeyword =
                keyword != null &&
                        !keyword.trim().isEmpty();

        boolean hasCategory =
                category != null &&
                        !category.trim().isEmpty();

        if (hasKeyword ||
                status != null ||
                hasCategory) {

            bookingPage =
                    bookingRepository
                            .searchAndFilterBookings(
                                    hasKeyword
                                            ? keyword.trim()
                                            : null,
                                    status,
                                    hasCategory
                                            ? category.trim()
                                            : null,
                                    pageable
                            );

        } else {

            bookingPage =
                    bookingRepository.findAll(
                            pageable
                    );
        }
        // Entity → DTO
        List<BookingResponse> bookings =
                bookingPage.getContent()
                        .stream()
                        .map(this::entityToDto)
                        .toList();

        return BookingPageResponse.builder()
                .bookings(bookings)
                .currentPage(
                        bookingPage.getNumber()
                )
                .pageSize(
                        bookingPage.getSize()
                )
                .totalElements(
                        bookingPage.getTotalElements()
                )
                .totalPages(
                        bookingPage.getTotalPages()
                )
                .last(
                        bookingPage.isLast()
                )
                .build();
    }
    // Get Active Bookings
    @Transactional(readOnly = true)
    public BookingPageResponse getActiveBookings(
            int page,
            int size
    ) {

        if (page < 0) {
            page = 0;
        }

        if (size <= 0) {
            size = 10;
        }

        Pageable pageable =
                PageRequest.of(
                        page,
                        size,
                        Sort.by(
                                Sort.Direction.DESC,
                                "bookingDate"
                        )
                );

        List<BookingStatus> activeStatuses =
                List.of(
                        BookingStatus.ASSIGNED,
                        BookingStatus.ON_THE_WAY,
                        BookingStatus.IN_PROGRESS
                );

        Page<Booking> bookingPage =
                bookingRepository.findByStatusIn(
                        activeStatuses,
                        pageable
                );

        List<BookingResponse> bookings =
                bookingPage.getContent()
                        .stream()
                        .map(this::entityToDto)
                        .toList();

        return BookingPageResponse.builder()
                .bookings(bookings)
                .currentPage(
                        bookingPage.getNumber()
                )
                .pageSize(
                        bookingPage.getSize()
                )
                .totalElements(
                        bookingPage.getTotalElements()
                )
                .totalPages(
                        bookingPage.getTotalPages()
                )
                .last(
                        bookingPage.isLast()
                )
                .build();
    }

    // Sort field whitelist
    private String resolveSortField(
            String sortBy
    ) {

        if (sortBy == null ||
                sortBy.trim().isEmpty()) {

            return "bookingDate";
        }

        return switch (
                sortBy.trim().toLowerCase()
                ) {

            case "date",
                 "bookingdate" ->
                    "bookingDate";

            case "amount" ->
                    "amount";

            case "status" ->
                    "status";

            case "customer",
                 "customername" ->
                    "customer.name";

            default ->
                    "bookingDate";
        };
    }

    // Sort direction
    private Sort.Direction resolveSortDirection(
            String sortOrder
    ) {

        if (sortOrder == null ||
                sortOrder.trim().isEmpty()) {

            return Sort.Direction.DESC;
        }

        return switch (
                sortOrder.trim().toLowerCase()
                ) {

            case "asc" ->
                    Sort.Direction.ASC;

            case "desc" ->
                    Sort.Direction.DESC;

            default ->
                    Sort.Direction.DESC;
        };
    }

    // Get booking by ID

    @Transactional(readOnly = true)
    public BookingResponse getBookingById(
            Long id
    ) {

        Booking booking =
                bookingRepository.findById(id)
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Booking not found with id: "
                                                + id
                                )
                        );

        return entityToDto(booking);
    }

    // Update booking status=
    @Transactional
    public BookingResponse updateBookingStatus(
            Long id,
            BookingStatus newStatus
    ) {

        Booking booking =
                bookingRepository.findByIdForUpdate(id)
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Booking not found with id: "
                                                + id
                                )
                        );

        BookingStatus currentStatus =
                booking.getStatus();

        validateStatusTransition(
                currentStatus,
                newStatus
        );

        booking.setStatus(newStatus);

        if ((newStatus == BookingStatus.COMPLETED || newStatus == BookingStatus.CANCELLED)
                && booking.getMechanic() != null) {
            Mechanic mechanic = mechanicRepository.findByIdForUpdate(booking.getMechanic().getId())
                    .orElse(booking.getMechanic());
            if (mechanic.getStatus() == MechanicStatus.BUSY
                    || mechanic.getStatus() == MechanicStatus.ON_THE_WAY) {
                mechanic.setStatus(MechanicStatus.AVAILABLE);
                mechanicRepository.save(mechanic);
            }
        }

        if (newStatus == BookingStatus.CANCELLED && currentStatus != BookingStatus.CANCELLED) {
            releaseSlotCapacity(booking);
        }

        Booking updatedBooking =
                bookingRepository.save(booking);

        BookingResponse response = entityToDto(updatedBooking);

        if (currentStatus != newStatus) {
            Payment payment = paymentRepository.findByBookingId(updatedBooking.getId()).orElse(null);
            String paymentMethod = payment != null ? payment.getPaymentMethod().name() : "Not Selected";
            String paymentStatus = payment != null ? payment.getPaymentStatus().name() : "PENDING";

            if (newStatus == BookingStatus.ASSIGNED) {
                eventPublisher.publishEvent(new BookingApprovedEvent(response, paymentMethod, paymentStatus));
            } else if (newStatus == BookingStatus.COMPLETED) {
                eventPublisher.publishEvent(new BookingCompletedEvent(response, paymentStatus, LocalDateTime.now()));
            }
        }

        return response;
    }
    // Get Pending Assignment Bookings

    @Transactional(readOnly = true)
    public BookingPageResponse getPendingAssignments(
            int page,
            int size
    ) {

        if (page < 0) {
            page = 0;
        }

        if (size <= 0) {
            size = 10;
        }

        Pageable pageable =
                PageRequest.of(
                        page,
                        size,
                        Sort.by(
                                Sort.Direction.DESC,
                                "bookingDate"
                        )
                );

        Page<Booking> bookingPage =
                bookingRepository
                        .findByStatusAndMechanicIsNull(
                                BookingStatus.PENDING,
                                pageable
                        );

        List<BookingResponse> bookings =
                bookingPage.getContent()
                        .stream()
                        .map(this::entityToDto)
                        .toList();

        return BookingPageResponse.builder()
                .bookings(bookings)
                .currentPage(
                        bookingPage.getNumber()
                )
                .pageSize(
                        bookingPage.getSize()
                )
                .totalElements(
                        bookingPage.getTotalElements()
                )
                .totalPages(
                        bookingPage.getTotalPages()
                )
                .last(
                        bookingPage.isLast()
                )
                .build();
    }
    // Delete Booking
    @Transactional
    public void deleteBooking(Long id) {

        Booking booking =
                bookingRepository.findById(id)
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Booking not found with id: " + id
                                )
                        );

        BookingStatus status = booking.getStatus();

        if (status != BookingStatus.PENDING &&
                status != BookingStatus.CANCELLED) {

            throw new BadRequestException(
                    "Booking cannot be deleted when status is: "
                            + status
            );
        }

        // Paid bookings cannot be deleted
        Payment payment =
                paymentRepository.findByBookingId(id)
                        .orElse(null);

        if (payment != null &&
                payment.getPaymentStatus() == PaymentStatus.PAID) {

            throw new BadRequestException(
                    "Paid booking cannot be deleted. Refund is required first."
            );
        }

        if (status == BookingStatus.PENDING) {
            releaseSlotCapacity(booking);
        }

        bookingRepository.delete(booking);
    }
    // Status transition validation
    private void validateStatusTransition(
            BookingStatus currentStatus,
            BookingStatus newStatus
    ) {

        if (currentStatus == newStatus) {
            return;
        }
        boolean validTransition =
                switch (currentStatus) {

                    case PENDING ->
                            newStatus == BookingStatus.ASSIGNED
                                    || newStatus == BookingStatus.CANCELLED;

                    case ASSIGNED ->
                            newStatus == BookingStatus.ON_THE_WAY
                                    || newStatus == BookingStatus.CANCELLED;

                    case ON_THE_WAY ->
                            newStatus == BookingStatus.IN_PROGRESS
                                    || newStatus == BookingStatus.CANCELLED;

                    case IN_PROGRESS ->
                            newStatus == BookingStatus.COMPLETED
                                    || newStatus == BookingStatus.CANCELLED;

                    case COMPLETED,
                         CANCELLED,
                         REJECTED ->
                            false;
                };
        if (!validTransition) {
            throw new BadRequestException(
                    "Invalid booking status transition: "
                            + currentStatus
                            + " -> "
                            + newStatus
            );
        }
    }
    // Create Booking
    @Transactional
    public BookingResponse createBooking(
            CreateBookingRequest request
    ) {
        return createBooking(request, null);
    }

    @Transactional
    public BookingResponse createBooking(
            CreateBookingRequest request,
            String idempotencyKey
    ) {

        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            Optional<IdempotencyRecord> existing =
                    idempotencyRecordRepository.findByIdempotencyKeyAndScopeAndOwnerEmail(
                            idempotencyKey.trim(),
                            "ADMIN_BOOKING",
                            "ADMIN"
                    );
            if (existing.isPresent()) {
                return bookingRepository.findById(existing.get().getResourceId())
                        .map(this::entityToDto)
                        .orElseThrow(() -> new ResourceNotFoundException("Cached booking no longer exists"));
            }
        }

        // Customer
        Customer customer =
                customerRepository.findById(
                        request.getCustomerId()
                ).orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Customer not found with id: "
                                        + request.getCustomerId()
                        )
                );

        // Vehicle
        Vehicle vehicle =
                vehicleRepository.findById(
                        request.getVehicleId()
                ).orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Vehicle not found with id: "
                                        + request.getVehicleId()
                        )
                );

        // Make sure vehicle belongs to selected customer
        if (!vehicle.getCustomer().getId()
                .equals(customer.getId())) {

            throw new BadRequestException(
                    "Vehicle does not belong to the selected customer"
            );
        }

        // Service
        Service service =
                serviceRepository.findById(
                        request.getServiceId()
                ).orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Service not found with id: "
                                        + request.getServiceId()
                        )
                );

        // Mechanic is optional — lock row if provided
        Mechanic mechanic = null;

        if (request.getMechanicId() != null) {

            mechanic =
                    mechanicRepository.findByIdForUpdate(
                            request.getMechanicId()
                    ).orElseThrow(() ->
                            new ResourceNotFoundException(
                                    "Mechanic not found with id: "
                                            + request.getMechanicId()
                            )
                    );

            if (mechanic.getStatus() != MechanicStatus.AVAILABLE) {
                throw new BadRequestException("Mechanic is not available");
            }
            mechanic.setStatus(MechanicStatus.BUSY);
            mechanicRepository.save(mechanic);
        }

        // Lock and reserve slot
        BookingSlot slot = lockAndReserveSlot(
                request.getSlotId(),
                request.getBookingDate(),
                request.getBookingTime()
        );

        // Determine booking status
        BookingStatus status =
                mechanic != null
                        ? BookingStatus.ASSIGNED
                        : BookingStatus.PENDING;

        // Create Booking
        Booking booking = new Booking();

        booking.setBookingCode(
                generateBookingCode()
        );

        booking.setCustomer(customer);
        booking.setVehicle(vehicle);
        booking.setService(service);
        booking.setMechanic(mechanic);
        booking.setSlot(slot);

        booking.setBookingDate(
                request.getBookingDate()
        );

        booking.setBookingTime(
                request.getBookingTime()
        );

        booking.setAmount(
                request.getAmount()
        );

        booking.setStatus(status);

        // Booking created by Admin
        booking.setCreatedBy(
                BookingCreatedBy.ADMIN
        );

        // Save Booking
        Booking savedBooking =
                bookingRepository.save(booking);

        // Create Admin Cash Payment automatically
        paymentService.createAdminCashPayment(
                savedBooking.getId()
        );

        BookingResponse response = entityToDto(savedBooking);

        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            idempotencyRecordRepository.save(
                    IdempotencyRecord.builder()
                            .idempotencyKey(idempotencyKey.trim())
                            .scope("ADMIN_BOOKING")
                            .ownerEmail("ADMIN")
                            .resourceId(savedBooking.getId())
                            .responsePayload(savedBooking.getBookingCode())
                            .build()
            );
        }

        eventPublisher.publishEvent(
                new BookingCreatedEvent(response, "CASH", PaymentStatus.UNPAID.name())
        );

        return response;
    }
    // Assign Mechanic to Booking
    @Transactional
    public BookingResponse assignMechanic(
            Long bookingId,
            AssignMechanicRequest request
    ) {

        // Lock booking to prevent concurrent approve/reject race
        Booking booking =
                bookingRepository.findByIdForUpdate(bookingId)
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Booking not found with id: "
                                                + bookingId
                                )
                        );

        // Booking must be PENDING
        if (booking.getStatus() != BookingStatus.PENDING) {

            throw new BadRequestException(
                    "Only PENDING bookings can be assigned"
            );
        }

        // Lock mechanic to prevent double assignment across concurrent bookings
        Mechanic mechanic =
                mechanicRepository.findByIdForUpdate(
                        request.getMechanicId()
                ).orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Mechanic not found with id: "
                                        + request.getMechanicId()
                        )
                );

        // Mechanic must be AVAILABLE
        if (mechanic.getStatus()
                != MechanicStatus.AVAILABLE) {

            throw new BadRequestException(
                    "Mechanic is not available"
            );
        }

        // Assign mechanic
        booking.setMechanic(mechanic);

        // Change booking status
        booking.setStatus(
                BookingStatus.ASSIGNED
        );

        // Mechanic becomes BUSY
        mechanic.setStatus(
                MechanicStatus.BUSY
        );

        // Save
        bookingRepository.save(booking);
        mechanicRepository.save(mechanic);

        BookingResponse response = entityToDto(booking);

        Payment payment = paymentRepository.findByBookingId(booking.getId()).orElse(null);
        String paymentMethod = payment != null ? payment.getPaymentMethod().name() : "Not Selected";
        String paymentStatus = payment != null ? payment.getPaymentStatus().name() : "PENDING";
        eventPublisher.publishEvent(new BookingApprovedEvent(response, paymentMethod, paymentStatus));

        return response;
    }
    @Transactional
    public BookingResponse createCustomerBooking(
            String customerEmail,
            CreateCustomerBookingRequest request
    ) {
        return createCustomerBooking(customerEmail, request, null);
    }

    @Transactional
    public BookingResponse createCustomerBooking(
            String customerEmail,
            CreateCustomerBookingRequest request,
            String idempotencyKey
    ) {

        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            Optional<IdempotencyRecord> existing =
                    idempotencyRecordRepository.findByIdempotencyKeyAndScopeAndOwnerEmail(
                            idempotencyKey.trim(),
                            "CUSTOMER_BOOKING",
                            customerEmail.toLowerCase()
                    );
            if (existing.isPresent()) {
                return bookingRepository.findById(existing.get().getResourceId())
                        .map(this::entityToDto)
                        .orElseThrow(() -> new ResourceNotFoundException("Cached booking no longer exists"));
            }
        }

        // Customer from JWT email
        Customer customer =
                customerRepository.findByEmail(customerEmail)
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Customer not found with email: "
                                                + customerEmail
                                )
                        );

        // Vehicle
        Vehicle vehicle =
                vehicleRepository.findById(
                        request.getVehicleId()
                ).orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Vehicle not found with id: "
                                        + request.getVehicleId()
                        )
                );

        // Vehicle must belong to logged-in customer
        if (!vehicle.getCustomer().getId()
                .equals(customer.getId())) {

            throw new BadRequestException(
                    "Vehicle does not belong to the logged-in customer"
            );
        }

        // Service
        Service service =
                serviceRepository.findById(
                        request.getServiceId()
                ).orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Service not found with id: "
                                        + request.getServiceId()
                        )
                );

        // Service must be active
        if (!Boolean.TRUE.equals(service.getActive())) {

            throw new BadRequestException(
                    "Selected service is currently unavailable"
            );
        }

        // Lock and reserve appointment slot (PESSIMISTIC_WRITE)
        BookingSlot slot = lockAndReserveSlot(
                request.getSlotId(),
                request.getBookingDate(),
                request.getBookingTime()
        );

        // Create Customer Booking
        Booking booking = new Booking();

        booking.setBookingCode(
                generateBookingCode()
        );

        booking.setCustomer(customer);
        booking.setVehicle(vehicle);
        booking.setService(service);
        booking.setSlot(slot);

        // Customer booking has no mechanic initially
        booking.setMechanic(null);

        booking.setBookingDate(
                request.getBookingDate()
        );

        booking.setBookingTime(
                request.getBookingTime()
        );

        // Amount comes from Service DB
        booking.setAmount(
                service.getPrice()
        );

        // Customer booking starts as PENDING
        booking.setStatus(
                BookingStatus.PENDING
        );

        // Booking created by Customer
        booking.setCreatedBy(
                BookingCreatedBy.CUSTOMER
        );

        // Save
        Booking savedBooking =
                bookingRepository.save(booking);

        BookingResponse response = entityToDto(savedBooking);

        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            idempotencyRecordRepository.save(
                    IdempotencyRecord.builder()
                            .idempotencyKey(idempotencyKey.trim())
                            .scope("CUSTOMER_BOOKING")
                            .ownerEmail(customerEmail.toLowerCase())
                            .resourceId(savedBooking.getId())
                            .responsePayload(savedBooking.getBookingCode())
                            .build()
            );
        }

        eventPublisher.publishEvent(
                new BookingCreatedEvent(response, "To be selected", "PENDING")
        );

        return response;
    }
    @Transactional(readOnly = true)
    public BookingPageResponse getCustomerBookings(
            String customerEmail,
            int page,
            int size
    ) {

        if (page < 0) {
            page = 0;
        }

        if (size <= 0) {
            size = 10;
        }

        // Logged-in customer
        Customer customer =
                customerRepository.findByEmail(customerEmail)
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Customer not found with email: "
                                                + customerEmail
                                )
                        );

        Pageable pageable =
                PageRequest.of(
                        page,
                        size,
                        Sort.by(
                                Sort.Direction.DESC,
                                "bookingDate"
                        )
                );

        Page<Booking> bookingPage =
                bookingRepository.findByCustomerId(
                        customer.getId(),
                        pageable
                );

        List<BookingResponse> bookings =
                bookingPage.getContent()
                        .stream()
                        .map(this::entityToDto)
                        .toList();

        return BookingPageResponse.builder()
                .bookings(bookings)
                .currentPage(
                        bookingPage.getNumber()
                )
                .pageSize(
                        bookingPage.getSize()
                )
                .totalElements(
                        bookingPage.getTotalElements()
                )
                .totalPages(
                        bookingPage.getTotalPages()
                )
                .last(
                        bookingPage.isLast()
                )
                .build();
    }
    @Transactional(readOnly = true)
    public BookingResponse getCustomerBookingById(
            String customerEmail,
            Long bookingId
    ) {

        Customer customer =
                customerRepository.findByEmail(customerEmail)
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Customer not found with email: "
                                                + customerEmail
                                )
                        );

        Booking booking =
                bookingRepository.findById(bookingId)
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Booking not found with id: "
                                                + bookingId
                                )
                        );

        // Ownership check
        if (!booking.getCustomer().getId()
                .equals(customer.getId())) {

            throw new BadRequestException(
                    "You are not authorized to access this booking"
            );
        }

        return entityToDto(booking);
    }
    @Transactional
    public BookingResponse rejectBooking(
            Long bookingId,
            String reason
    ) {

        if (reason == null || reason.trim().isEmpty()) {
            throw new BadRequestException("Rejection reason is required");
        }

        Booking booking =
                bookingRepository.findByIdForUpdate(bookingId)
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Booking not found with id: "
                                                + bookingId
                                )
                        );

        // Only PENDING bookings can be rejected
        if (booking.getStatus() != BookingStatus.PENDING) {

            throw new BadRequestException(
                    "Only PENDING bookings can be rejected"
            );
        }

        // Save rejection reason
        booking.setRejectionReason(reason.trim());

        // Change booking status
        booking.setStatus(BookingStatus.REJECTED);

        releaseSlotCapacity(booking);

        Booking savedBooking =
                bookingRepository.save(booking);

        BookingResponse response = entityToDto(savedBooking);
        eventPublisher.publishEvent(new BookingRejectedEvent(response));

        return response;
    }
    // Entity → DTO
    private BookingResponse entityToDto(
            Booking booking
    ) {

        return BookingResponse.builder()
                .id(booking.getId())
                .bookingCode(
                        booking.getBookingCode()
                )
                .customerName(
                        booking.getCustomer().getName()
                )
                .customerEmail(
                        booking.getCustomer().getEmail()
                )
                .vehicleName(
                        booking.getVehicle()
                                .getVehicleModel()
                )
                .vehicleNumber(
                        booking.getVehicle()
                                .getVehicleNumber()
                )
                .serviceName(
                        booking.getService()
                                .getServiceName()
                )
                .mechanicName(
                        booking.getMechanic() != null
                                ? booking.getMechanic().getName()
                                : null
                )
                .amount(
                        booking.getAmount()
                )
                .bookingDate(
                        booking.getBookingDate()
                )
                .bookingTime(
                        booking.getBookingTime()
                )
                .status(
                        booking.getStatus().name()
                )
                .createdBy(
                        booking.getCreatedBy().name()
                )
                .rejectionReason(
                        booking.getRejectionReason()
                )
                .slotId(
                        booking.getSlot() != null
                                ? booking.getSlot().getId()
                                : null
                )
                .build();
    }

    private BookingSlot lockAndReserveSlot(
            Long slotId,
            LocalDate bookingDate,
            LocalTime bookingTime
    ) {
        BookingSlot slot;

        if (slotId != null) {
            slot = bookingSlotRepository.findByIdForUpdate(slotId)
                    .orElseThrow(() ->
                            new ResourceNotFoundException(
                                    "Booking slot not found with id: " + slotId
                            )
                    );

            if ((bookingDate != null && !slot.getSlotDate().equals(bookingDate))
                    || (bookingTime != null && !slot.getStartTime().equals(bookingTime))) {
                throw new BadRequestException(
                        "Selected slot does not match the requested booking date and time"
                );
            }
        } else {
            // Check without locking first to avoid InnoDB gap-lock deadlock with REQUIRES_NEW
            if (bookingSlotRepository.findBySlotDateAndStartTime(bookingDate, bookingTime).isEmpty()) {
                bookingSlotService.ensureSlotExists(bookingDate, bookingTime);
            }

            slot = bookingSlotRepository.findBySlotDateAndStartTimeForUpdate(
                            bookingDate,
                            bookingTime
                    )
                    .orElseThrow(() ->
                            new ResourceNotFoundException(
                                    "Booking slot not found for date " + bookingDate + " and time " + bookingTime
                            )
                    );
        }

        if (!slot.hasAvailableCapacity()) {
            throw new SlotUnavailableException(
                    "Selected appointment slot is unavailable or already fully booked"
            );
        }

        slot.incrementBookedCount();
        return bookingSlotRepository.save(slot);
    }

    private void releaseSlotCapacity(Booking booking) {
        if (booking.getSlot() == null) {
            return;
        }
        bookingSlotRepository.findByIdForUpdate(booking.getSlot().getId())
                .ifPresent(slot -> {
                    slot.decrementBookedCount();
                    bookingSlotRepository.save(slot);
                });
    }
    private String generateBookingCode() {

        return "BK"
                + System.currentTimeMillis()
                + "-"
                + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
    }
}