package com.lowell.servicerequest.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record UpdateTicketStatusRequest(
        @NotNull(message = "Status is required.")
        @Pattern(regexp = "New|In Progress|Resolved", message = "Status must be New, In Progress or Resolved.")
        String status) {
}
