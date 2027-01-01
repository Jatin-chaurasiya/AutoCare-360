package com.instantmechanic;

import com.instantmechanic.dto.booking.BookingResponse;
import com.instantmechanic.dto.booking.CreateCustomerBookingRequest;
import com.instantmechanic.entity.BookingSlot;
import com.instantmechanic.entity.Customer;
import com.instantmechanic.entity.Service;
import com.instantmechanic.entity.Vehicle;
import com.instantmechanic.enums.BookingStatus;
import com.instantmechanic.exception.BadRequestException;
import com.instantmechanic.exception.SlotUnavailableException;
import com.instantmechanic.repository.*;
import com.instantmechanic.service.BookingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class SlotConcurrencyIntegrationTest {

    @Autowired
    private BookingService bookingService;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private BookingSlotRepository bookingSlotRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private VehicleRepository vehicleRepository;

    @Autowired
    private ServiceRepository serviceRepository;

    @Autowired
    private PaymentRepository paymentRepository;

    private Customer customerA;
    private Customer customerB;
    private Vehicle vehicleA;
    private Vehicle vehicleB;
    private Service activeService;
    private Service inactiveService;

    @BeforeEach
    void setUp() {
        paymentRepository.deleteAll();
        bookingRepository.deleteAll();
        bookingSlotRepository.deleteAll();
        vehicleRepository.deleteAll();
        customerRepository.deleteAll();
        serviceRepository.deleteAll();

        customerA = customerRepository.save(createCustomer("Customer A", "a@test.com"));
        customerB = customerRepository.save(createCustomer("Customer B", "b@test.com"));

        vehicleA = vehicleRepository.save(createVehicle("MH01AA1001", "Honda City", customerA));
        vehicleB = vehicleRepository.save(createVehicle("MH01BB2002", "Hyundai Creta", customerB));

        activeService = serviceRepository.save(createService("Full Service", true));
        inactiveService = serviceRepository.save(createService("Discontinued Service", false));
    }

    @Test
    void shouldBookSlotSuccessfully() {
        LocalDate date = LocalDate.of(2027, 1, 5);
        LocalTime time = LocalTime.of(10, 0);

        BookingSlot slot = bookingSlotRepository.save(BookingSlot.builder()
                .slotDate(date)
                .startTime(time)
                .endTime(time.plusHours(1))
                .capacity(1)
                .bookedCount(0)
                .active(true)
                .build());

        BookingResponse response = bookingService.createCustomerBooking(
                customerA.getEmail(),
                CreateCustomerBookingRequest.builder()
                        .vehicleId(vehicleA.getId())
                        .serviceId(activeService.getId())
                        .bookingDate(date)
                        .bookingTime(time)
                        .slotId(slot.getId())
                        .build()
        );

        assertNotNull(response.getId());
        assertEquals(slot.getId(), response.getSlotId());

        BookingSlot updatedSlot = bookingSlotRepository.findById(slot.getId()).orElseThrow();
        assertEquals(1, updatedSlot.getBookedCount());
    }

    @Test
    void shouldRejectBookingForUnavailableSlot() {
        LocalDate date = LocalDate.of(2027, 1, 6);
        LocalTime time = LocalTime.of(11, 0);

        BookingSlot fullSlot = bookingSlotRepository.save(BookingSlot.builder()
                .slotDate(date)
                .startTime(time)
                .capacity(1)
                .bookedCount(1)
                .active(true)
                .build());

        assertThrows(SlotUnavailableException.class, () ->
                bookingService.createCustomerBooking(
                        customerA.getEmail(),
                        CreateCustomerBookingRequest.builder()
                                .vehicleId(vehicleA.getId())
                                .serviceId(activeService.getId())
                                .bookingDate(date)
                                .bookingTime(time)
                                .slotId(fullSlot.getId())
                                .build()
                )
        );
    }

    @Test
    void shouldAllowOnlyOneBookingWhenTwoCustomersBookSameSlotConcurrently() throws Exception {
        LocalDate date = LocalDate.of(2027, 1, 5);
        LocalTime time = LocalTime.of(10, 0);

        BookingSlot slot = bookingSlotRepository.save(BookingSlot.builder()
                .slotDate(date)
                .startTime(time)
                .capacity(1)
                .bookedCount(0)
                .active(true)
                .build());

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<BookingResponse> successes = Collections.synchronizedList(new ArrayList<>());
        List<Throwable> failures = Collections.synchronizedList(new ArrayList<>());

        Callable<Void> taskA = () -> {
            startLatch.await();
            try {
                successes.add(bookingService.createCustomerBooking(
                        customerA.getEmail(),
                        CreateCustomerBookingRequest.builder()
                                .vehicleId(vehicleA.getId())
                                .serviceId(activeService.getId())
                                .bookingDate(date)
                                .bookingTime(time)
                                .slotId(slot.getId())
                                .build()
                ));
            } catch (Throwable t) {
                failures.add(t);
            }
            return null;
        };

        Callable<Void> taskB = () -> {
            startLatch.await();
            try {
                successes.add(bookingService.createCustomerBooking(
                        customerB.getEmail(),
                        CreateCustomerBookingRequest.builder()
                                .vehicleId(vehicleB.getId())
                                .serviceId(activeService.getId())
                                .bookingDate(date)
                                .bookingTime(time)
                                .slotId(slot.getId())
                                .build()
                ));
            } catch (Throwable t) {
                failures.add(t);
            }
            return null;
        };

        Future<Void> f1 = executor.submit(taskA);
        Future<Void> f2 = executor.submit(taskB);
        startLatch.countDown();
        f1.get(15, TimeUnit.SECONDS);
        f2.get(15, TimeUnit.SECONDS);
        executor.shutdown();

        assertEquals(1, successes.size(), "Exactly one customer should win the slot");
        assertEquals(1, failures.size(), "Second customer should receive SlotUnavailableException");
        assertInstanceOf(SlotUnavailableException.class, failures.get(0));

        BookingSlot reloaded = bookingSlotRepository.findById(slot.getId()).orElseThrow();
        assertEquals(1, reloaded.getBookedCount());
        assertEquals(1, bookingRepository.count());
    }

    @Test
    void shouldAllowTwoCustomersToBookDifferentSlotsConcurrently() throws Exception {
        LocalDate date = LocalDate.of(2027, 1, 7);
        BookingSlot slot1 = bookingSlotRepository.save(BookingSlot.builder()
                .slotDate(date).startTime(LocalTime.of(10, 0)).capacity(1).bookedCount(0).active(true).build());
        BookingSlot slot2 = bookingSlotRepository.save(BookingSlot.builder()
                .slotDate(date).startTime(LocalTime.of(11, 0)).capacity(1).bookedCount(0).active(true).build());

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startLatch = new CountDownLatch(1);

        Future<BookingResponse> f1 = executor.submit(() -> {
            startLatch.await();
            return bookingService.createCustomerBooking(
                    customerA.getEmail(),
                    CreateCustomerBookingRequest.builder()
                            .vehicleId(vehicleA.getId())
                            .serviceId(activeService.getId())
                            .bookingDate(date)
                            .bookingTime(LocalTime.of(10, 0))
                            .slotId(slot1.getId())
                            .build()
            );
        });

        Future<BookingResponse> f2 = executor.submit(() -> {
            startLatch.await();
            return bookingService.createCustomerBooking(
                    customerB.getEmail(),
                    CreateCustomerBookingRequest.builder()
                            .vehicleId(vehicleB.getId())
                            .serviceId(activeService.getId())
                            .bookingDate(date)
                            .bookingTime(LocalTime.of(11, 0))
                            .slotId(slot2.getId())
                            .build()
            );
        });

        startLatch.countDown();
        assertNotNull(f1.get(15, TimeUnit.SECONDS));
        assertNotNull(f2.get(15, TimeUnit.SECONDS));
        executor.shutdown();

        assertEquals(1, bookingSlotRepository.findById(slot1.getId()).orElseThrow().getBookedCount());
        assertEquals(1, bookingSlotRepository.findById(slot2.getId()).orElseThrow().getBookedCount());
    }

    @Test
    void shouldRollbackSlotStateWhenBookingValidationFails() {
        LocalDate date = LocalDate.of(2027, 1, 8);
        LocalTime time = LocalTime.of(14, 0);

        BookingSlot slot = bookingSlotRepository.save(BookingSlot.builder()
                .slotDate(date).startTime(time).capacity(1).bookedCount(0).active(true).build());

        assertThrows(BadRequestException.class, () ->
                bookingService.createCustomerBooking(
                        customerA.getEmail(),
                        CreateCustomerBookingRequest.builder()
                                .vehicleId(vehicleA.getId())
                                .serviceId(inactiveService.getId())
                                .bookingDate(date)
                                .bookingTime(time)
                                .slotId(slot.getId())
                                .build()
                )
        );

        assertEquals(0, bookingSlotRepository.findById(slot.getId()).orElseThrow().getBookedCount());
    }

    @Test
    void shouldReleaseSlotCapacityOnCancellationAndRejection() {
        LocalDate date = LocalDate.of(2027, 1, 9);
        LocalTime time = LocalTime.of(15, 0);

        BookingSlot slot = bookingSlotRepository.save(BookingSlot.builder()
                .slotDate(date).startTime(time).capacity(1).bookedCount(0).active(true).build());

        // 1. Book and Cancel -> capacity released
        BookingResponse first = bookingService.createCustomerBooking(
                customerA.getEmail(),
                CreateCustomerBookingRequest.builder()
                        .vehicleId(vehicleA.getId())
                        .serviceId(activeService.getId())
                        .bookingDate(date)
                        .bookingTime(time)
                        .slotId(slot.getId())
                        .build()
        );
        assertEquals(1, bookingSlotRepository.findById(slot.getId()).orElseThrow().getBookedCount());

        bookingService.updateBookingStatus(first.getId(), BookingStatus.CANCELLED);
        assertEquals(0, bookingSlotRepository.findById(slot.getId()).orElseThrow().getBookedCount());

        // 2. Book again and Reject -> capacity released
        BookingResponse second = bookingService.createCustomerBooking(
                customerB.getEmail(),
                CreateCustomerBookingRequest.builder()
                        .vehicleId(vehicleB.getId())
                        .serviceId(activeService.getId())
                        .bookingDate(date)
                        .bookingTime(time)
                        .slotId(slot.getId())
                        .build()
        );
        assertEquals(1, bookingSlotRepository.findById(slot.getId()).orElseThrow().getBookedCount());

        bookingService.rejectBooking(second.getId(), "Mechanic unavailable");
        assertEquals(0, bookingSlotRepository.findById(slot.getId()).orElseThrow().getBookedCount());
    }

    private Customer createCustomer(String name, String email) {
        Customer c = new Customer();
        c.setName(name);
        c.setEmail(email);
        c.setPhone("9876543210");
        c.setAddress("Noida");
        return c;
    }

    private Vehicle createVehicle(String number, String model, Customer owner) {
        Vehicle v = new Vehicle();
        v.setVehicleNumber(number);
        v.setVehicleModel(model);
        v.setCustomer(owner);
        return v;
    }

    private Service createService(String name, boolean active) {
        Service s = new Service();
        s.setServiceName(name);
        s.setCategory("Maintenance");
        s.setDescription("Standard checkup");
        s.setPrice(BigDecimal.valueOf(999));
        s.setDurationMinutes(60);
        s.setActive(active);
        return s;
    }
}
