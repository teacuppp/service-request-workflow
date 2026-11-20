package com.lowell.servicerequest.controller;

import com.lowell.servicerequest.dto.CreateTicketRequest;
import com.lowell.servicerequest.dto.StatusHistoryResponse;
import com.lowell.servicerequest.dto.TicketResponse;
import com.lowell.servicerequest.dto.UpdateTicketStatusRequest;
import com.lowell.servicerequest.service.D12DemoDatabaseGuard;
import com.lowell.servicerequest.service.D12WriterDatabaseGuard;
import com.lowell.servicerequest.service.D6DatabaseGuard;
import com.lowell.servicerequest.service.DatabaseGuard;
import com.lowell.servicerequest.service.TicketService;
import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.PessimisticLockException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.constraints.Positive;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.net.URI;
import java.sql.SQLException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

@RestController
@Profile(DatabaseGuard.LOCAL_PROFILE)
@RequestMapping("/api/tickets")
public class TicketController {

    private final TicketService ticketService;

    public TicketController(TicketService ticketService) {
        this.ticketService = ticketService;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<TicketResponse> create(@RequestBody CreateTicketRequest request) {
        TicketResponse ticket = ticketService.create(request);
        return ResponseEntity.created(URI.create("/api/tickets/" + ticket.id())).body(ticket);
    }

    @GetMapping
    public List<TicketResponse> findAll() {
        return ticketService.findAll();
    }

    @GetMapping("/{id}")
    public ResponseEntity<TicketResponse> findDetail(@PathVariable("id") @Positive long id) {
        return ResponseEntity.of(ticketService.findDetail(id));
    }

    @GetMapping("/{id}/history")
    public List<StatusHistoryResponse> findHistory(@PathVariable("id") @Positive long id) {
        return ticketService.findHistory(id);
    }

    @PatchMapping(value = "/{id}/status", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> updateStatus(@PathVariable("id") @Positive long id,
                                          @RequestBody UpdateTicketStatusRequest request) {
        try {
            return ResponseEntity.ok(ticketService.updateStatus(id, request));
        } catch (DataAccessException | PersistenceException | TransactionException failure) {
            // The call through the Service proxy includes commit. Map its failure outside the transaction.
            ProblemDetail problem = isLockFailure(failure)
                    ? ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                            "The ticket status could not be updated because the database is busy.")
                    : ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                            "The ticket status could not be updated.");
            return ResponseEntity.of(problem).build();
        }
    }

    @ExceptionHandler(TicketService.TicketNotFoundException.class)
    ProblemDetail ticketNotFound() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Ticket does not exist.");
    }

    @ExceptionHandler(TicketService.InvalidStatusTransitionException.class)
    ProblemDetail invalidStatusTransition(TicketService.InvalidStatusTransitionException failure) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "The requested status transition is not allowed.");
        problem.setProperty("fromStatus", failure.getFromStatus());
        problem.setProperty("toStatus", failure.getToStatus());
        return problem;
    }

    @ExceptionHandler(DatabaseGuard.Rejected.class)
    ProblemDetail databaseUnavailable(DatabaseGuard.Rejected failure) {
        if (failure instanceof D12DemoDatabaseGuard.Rejected || failure instanceof D12WriterDatabaseGuard.Rejected) {
            return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                    "The isolated D12 database could not be verified.");
        }
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                failure instanceof D6DatabaseGuard.Rejected
                        ? "The isolated D6 database could not be verified."
                        : "The isolated D10 database could not be verified.");
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ProblemDetail invalidFields(ConstraintViolationException exception) {
        Map<String, String> errors = new TreeMap<>();
        exception.getConstraintViolations().forEach(violation ->
                errors.put(violation.getPropertyPath().toString(), violation.getMessage()));
        return fieldError(errors);
    }

    @ExceptionHandler(TicketService.UnknownCategoryException.class)
    ProblemDetail unknownCategory() {
        return fieldError(Map.of("categoryId", "Category does not exist."));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail invalidJson(HttpServletRequest request) {
        String detail = HttpMethod.PATCH.matches(request.getMethod())
                ? "Expected a JSON object containing only status as a string."
                : "Expected a JSON object containing only title, description and categoryId with their correct types.";
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, HandlerMethodValidationException.class,
            TicketService.InvalidTicketIdException.class})
    ProblemDetail invalidTicketId() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Ticket id must be a positive integer.");
    }

    private static ProblemDetail fieldError(Map<String, String> errors) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Ticket validation failed.");
        problem.setProperty("errors", errors);
        return problem;
    }

    private static boolean isLockFailure(Throwable failure) {
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Throwable cause = failure; cause != null && seen.add(cause); cause = cause.getCause()) {
            if (cause instanceof SQLException sql && (sql.getErrorCode() == 1205 || sql.getErrorCode() == 1213)) {
                return true;
            }
            if (cause instanceof CannotAcquireLockException || cause instanceof PessimisticLockException
                    || cause instanceof LockTimeoutException) {
                return true;
            }
        }
        return false;
    }
}
