package com.lowell.servicerequest.dto;

import java.time.Instant;

public record TicketResponse(
        Long id,
        String title,
        String description,
        Long categoryId,
        Long createdBy,
        String status,
        Instant createdAt) {
}
