package com.lowell.servicerequest.repository;

import com.lowell.servicerequest.entity.Ticket;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TicketRepository extends JpaRepository<Ticket, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select ticket from Ticket ticket where ticket.id = :id")
    Optional<Ticket> findByIdForUpdate(@Param("id") Long id);

    Optional<Ticket> findByIdAndCreatedBy(Long id, Long createdBy);

    List<Ticket> findAllByCreatedByOrderByCreatedAtDescIdDesc(Long createdBy);

    List<Ticket> findAllByOrderByCreatedAtDescIdDesc();
}
