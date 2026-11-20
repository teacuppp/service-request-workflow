package com.lowell.servicerequest.dto;

import com.lowell.servicerequest.entity.StatusHistory;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;

public record StatusHistoryResponse(Long id, Long ticketId, Long changedBy, String fromStatus, String toStatus,
                                    String changedAt) {

    private static final DateTimeFormatter UTC_MICROSECONDS = new DateTimeFormatterBuilder()
            .appendInstant(6)
            .toFormatter();

    public static StatusHistoryResponse from(StatusHistory history) {
        return new StatusHistoryResponse(history.getId(), history.getTicketId(), history.getChangedBy(),
                history.getFromStatus(), history.getToStatus(),
                UTC_MICROSECONDS.format(history.getChangedAt().toInstant(ZoneOffset.UTC)));
    }
}
