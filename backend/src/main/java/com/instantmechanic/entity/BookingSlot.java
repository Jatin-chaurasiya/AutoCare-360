package com.instantmechanic.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Entity
@Table(
        name = "booking_slots",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_booking_slot_date_time",
                        columnNames = {"slot_date", "start_time"}
                )
        },
        indexes = {
                @Index(name = "idx_slot_date_active", columnList = "slot_date, active")
        },
        check = {
                @CheckConstraint(
                        name = "chk_booking_slot_capacity",
                        constraint = "capacity >= 1 AND booked_count >= 0 AND booked_count <= capacity"
                )
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BookingSlot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "slot_date", nullable = false)
    private LocalDate slotDate;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time")
    private LocalTime endTime;

    @Column(name = "capacity", nullable = false)
    @Builder.Default
    private Integer capacity = 1;

    @Column(name = "booked_count", nullable = false)
    @Builder.Default
    private Integer bookedCount = 0;

    @Column(name = "active", nullable = false)
    @Builder.Default
    private Boolean active = true;

    @Version
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
        if (capacity == null || capacity < 1) {
            capacity = 1;
        }
        if (bookedCount == null || bookedCount < 0) {
            bookedCount = 0;
        }
        if (active == null) {
            active = true;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public boolean hasAvailableCapacity() {
        return Boolean.TRUE.equals(active)
                && bookedCount != null
                && capacity != null
                && bookedCount < capacity;
    }

    public void incrementBookedCount() {
        this.bookedCount = (this.bookedCount == null ? 0 : this.bookedCount) + 1;
    }

    public void decrementBookedCount() {
        if (this.bookedCount != null && this.bookedCount > 0) {
            this.bookedCount = this.bookedCount - 1;
        }
    }
}
