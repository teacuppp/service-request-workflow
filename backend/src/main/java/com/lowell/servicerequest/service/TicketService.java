package com.lowell.servicerequest.service;

import com.lowell.servicerequest.dto.CreateTicketRequest;
import com.lowell.servicerequest.dto.StatusHistoryResponse;
import com.lowell.servicerequest.dto.TicketResponse;
import com.lowell.servicerequest.dto.UpdateTicketStatusRequest;
import com.lowell.servicerequest.entity.StatusHistory;
import com.lowell.servicerequest.entity.Ticket;
import com.lowell.servicerequest.repository.CategoryRepository;
import com.lowell.servicerequest.repository.StatusHistoryRepository;
import com.lowell.servicerequest.repository.TicketRepository;
import com.lowell.servicerequest.security.CurrentActorProvider;
import com.lowell.servicerequest.security.CurrentActorProvider.Actor;
import com.lowell.servicerequest.security.CurrentActorProvider.Role;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import org.springframework.context.annotation.Profile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Service
@Profile(DatabaseGuard.LOCAL_PROFILE)
public class TicketService {

    private final TicketRepository ticketRepository;
    private final CategoryRepository categoryRepository;
    private final CurrentActorProvider currentActorProvider;
    private final Validator validator;
    private final DatabaseGuard databaseGuard;
    private final StatusHistoryRepository statusHistoryRepository;
    private final Clock clock;

    public TicketService(TicketRepository ticketRepository, CategoryRepository categoryRepository,
                         CurrentActorProvider currentActorProvider, Validator validator,
                         DatabaseGuard databaseGuard, StatusHistoryRepository statusHistoryRepository, Clock clock) {
        this.ticketRepository = ticketRepository;
        this.categoryRepository = categoryRepository;
        this.currentActorProvider = currentActorProvider;
        this.validator = validator;
        this.databaseGuard = databaseGuard;
        this.statusHistoryRepository = statusHistoryRepository;
        this.clock = clock;
    }

    @Transactional
    public TicketResponse create(CreateTicketRequest request) {
        Actor actor = currentActorProvider.requireCurrentActor();
        if (actor.role() != Role.REQUESTER) {
            throw new AccessDeniedException("Only requesters can create tickets.");
        }
        CreateTicketRequest normalized = new CreateTicketRequest(
                strip(request.title()), strip(request.description()), request.categoryId());
        Set<ConstraintViolation<CreateTicketRequest>> violations = validator.validate(normalized);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }

        databaseGuard.requireIsolatedDatabase();
        if (!categoryRepository.existsById(normalized.categoryId())) {
            throw new UnknownCategoryException();
        }

        LocalDateTime createdAt = LocalDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
        Ticket ticket = Ticket.open(normalized.title(), normalized.description(), normalized.categoryId(),
                actor.userId(), createdAt);
        return toResponse(ticketRepository.save(ticket));
    }

    @Transactional
    public TicketResponse updateStatus(Long ticketId, UpdateTicketStatusRequest request) {
        Actor actor = currentActorProvider.requireCurrentActor();
        if (actor.role() != Role.ADMINISTRATOR) {
            throw new AccessDeniedException("Only administrators can update ticket status.");
        }
        Set<ConstraintViolation<UpdateTicketStatusRequest>> violations = validator.validate(request);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }

        databaseGuard.requireIsolatedDatabase();
        Ticket ticket = ticketRepository.findByIdForUpdate(ticketId).orElseThrow(TicketNotFoundException::new);
        String fromStatus = ticket.getStatus();
        String toStatus = request.status();
        boolean allowed = switch (fromStatus) {
            case "New" -> "In Progress".equals(toStatus);
            case "In Progress" -> "Resolved".equals(toStatus);
            default -> false;
        };
        if (!allowed) {
            throw new InvalidStatusTransitionException(fromStatus, toStatus);
        }

        ticket.changeStatus(toStatus);
        // Send the UPDATE before saving history, since IDENTITY can insert immediately on save.
        ticketRepository.flush();
        LocalDateTime changedAt = LocalDateTime.ofInstant(clock.instant().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
        statusHistoryRepository.save(new StatusHistory(ticket.getId(), actor.userId(), fromStatus, toStatus, changedAt));
        statusHistoryRepository.flush();
        return toResponse(ticket);
    }

    @Transactional(readOnly = true)
    public Optional<TicketResponse> findDetail(long id) {
        Actor actor = currentActorProvider.requireCurrentActor();
        databaseGuard.requireIsolatedDatabase();
        Optional<Ticket> ticket = switch (actor.role()) {
            case REQUESTER -> ticketRepository.findByIdAndCreatedBy(id, actor.userId());
            case ADMINISTRATOR -> ticketRepository.findById(id);
        };
        return ticket.map(TicketService::toResponse);
    }

    @Transactional(readOnly = true)
    public List<TicketResponse> findAll() {
        Actor actor = currentActorProvider.requireCurrentActor();
        databaseGuard.requireIsolatedDatabase();
        List<Ticket> tickets = switch (actor.role()) {
            case REQUESTER -> ticketRepository.findAllByCreatedByOrderByCreatedAtDescIdDesc(actor.userId());
            case ADMINISTRATOR -> ticketRepository.findAllByOrderByCreatedAtDescIdDesc();
        };
        return tickets.stream().map(TicketService::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<StatusHistoryResponse> findHistory(long ticketId) {
        Actor actor = currentActorProvider.requireCurrentActor();
        if (ticketId <= 0) {
            throw new InvalidTicketIdException();
        }

        databaseGuard.requireIsolatedDatabase();
        Optional<Ticket> ticket = switch (actor.role()) {
            case REQUESTER -> ticketRepository.findByIdAndCreatedBy(ticketId, actor.userId());
            case ADMINISTRATOR -> ticketRepository.findById(ticketId);
        };
        if (ticket.isEmpty()) {
            throw new TicketNotFoundException();
        }

        return statusHistoryRepository.findAllByTicketIdOrderByChangedAtDescIdDesc(ticketId).stream()
                .map(StatusHistoryResponse::from)
                .toList();
    }

    private static String strip(String value) {
        return value == null ? null : value.strip();
    }

    private static TicketResponse toResponse(Ticket ticket) {
        return new TicketResponse(ticket.getId(), ticket.getTitle(), ticket.getDescription(),
                ticket.getCategoryId(), ticket.getCreatedBy(), ticket.getStatus(),
                ticket.getCreatedAt().toInstant(ZoneOffset.UTC));
    }

    public static final class UnknownCategoryException extends RuntimeException {
    }

    public static final class TicketNotFoundException extends RuntimeException {
    }

    public static final class InvalidTicketIdException extends RuntimeException {
    }

    public static final class InvalidStatusTransitionException extends RuntimeException {
        private final String fromStatus;
        private final String toStatus;

        public InvalidStatusTransitionException(String fromStatus, String toStatus) {
            super("The requested status transition is not allowed.");
            this.fromStatus = fromStatus;
            this.toStatus = toStatus;
        }

        public String getFromStatus() {
            return fromStatus;
        }

        public String getToStatus() {
            return toStatus;
        }
    }
}
