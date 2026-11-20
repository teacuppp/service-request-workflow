package com.lowell.servicerequest.repository;

import com.lowell.servicerequest.entity.StatusHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StatusHistoryRepository extends JpaRepository<StatusHistory, Long> {

    List<StatusHistory> findAllByTicketIdOrderByChangedAtDescIdDesc(Long ticketId);
}
