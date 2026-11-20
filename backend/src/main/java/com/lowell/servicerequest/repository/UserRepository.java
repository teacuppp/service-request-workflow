package com.lowell.servicerequest.repository;

import com.lowell.servicerequest.entity.ApplicationUser;
import org.springframework.data.repository.Repository;

import java.util.Optional;

public interface UserRepository extends Repository<ApplicationUser, Long> {

    Optional<ApplicationUser> findByUsername(String username);
}
