package com.instantmechanic.repository;

import com.instantmechanic.entity.BookingSlot;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;

public interface BookingSlotRepository extends JpaRepository<BookingSlot, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM BookingSlot s WHERE s.id = :slotId")
    Optional<BookingSlot> findByIdForUpdate(@Param("slotId") Long slotId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM BookingSlot s WHERE s.slotDate = :slotDate AND s.startTime = :startTime")
    Optional<BookingSlot> findBySlotDateAndStartTimeForUpdate(
            @Param("slotDate") LocalDate slotDate,
            @Param("startTime") LocalTime startTime
    );

    Optional<BookingSlot> findBySlotDateAndStartTime(
            LocalDate slotDate,
            LocalTime startTime
    );
}
