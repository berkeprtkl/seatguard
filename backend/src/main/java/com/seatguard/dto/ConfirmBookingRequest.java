package com.seatguard.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ConfirmBookingRequest(
        @NotBlank(message = "userId bos olamaz")
        @Size(max = 100, message = "userId en fazla 100 karakter olabilir")
        @Pattern(regexp = "^[a-zA-Z0-9._@-]+$", message = "userId gecersiz karakter iceriyor")
        String userId
) {
}
