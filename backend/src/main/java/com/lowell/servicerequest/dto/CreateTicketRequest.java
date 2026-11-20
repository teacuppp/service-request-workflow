package com.lowell.servicerequest.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record CreateTicketRequest(
        @NotBlank(message = "Title is required.")
        @Size(max = 200, message = "Title must be at most 200 characters.")
        String title,

        @NotBlank(message = "Description is required.")
        @Size(max = 10_000, message = "Description must be at most 10000 characters.")
        String description,

        @NotNull(message = "Category id is required.")
        @Positive(message = "Category id must be positive.")
        Long categoryId) {
}
