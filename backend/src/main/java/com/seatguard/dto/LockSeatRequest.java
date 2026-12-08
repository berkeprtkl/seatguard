package com.seatguard.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record LockSeatRequest(
        @NotBlank(message = "userId bos olamaz")
        @Size(max = 100, message = "userId en fazla 100 karakter olabilir")
        @Pattern(regexp = "^[a-zA-Z0-9._@-]+$", message = "userId gecersiz karakter iceriyor")
        String userId,

        @Min(value = 5, message = "Kilit suresi en az 5 saniye olmalidir")
        @Max(value = 1800, message = "Kilit suresi en fazla 1800 saniye olabilir")
        Long lockDurationSeconds
) {
    public LockSeatRequest(String userId) {
        this(userId, null);
    }
}
