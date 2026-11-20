package com.lowell.servicerequest.repository;

import com.lowell.servicerequest.entity.Category;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface CategoryRepository extends JpaRepository<Category, Long> {
    List<Category> findAllByOrderByNameAscIdAsc();

    Optional<Category> findByName(String name);
}
