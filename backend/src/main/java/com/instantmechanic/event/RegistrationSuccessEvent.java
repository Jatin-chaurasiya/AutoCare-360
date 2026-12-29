package com.instantmechanic.event;

public record RegistrationSuccessEvent(
        String name,
        String email
) {
}
