package com.lowell.servicerequest.controller;

import com.lowell.servicerequest.service.CategoryDirectory;
import com.lowell.servicerequest.service.CategoryDirectory.CategoryResponse;
import com.lowell.servicerequest.service.D12WriterDatabaseGuard;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@Profile(D12WriterDatabaseGuard.PROFILE)
public class CategoryController {
    private final CategoryDirectory directory;

    public CategoryController(CategoryDirectory directory) {
        this.directory = directory;
    }

    @GetMapping("/api/categories")
    public List<CategoryResponse> list() {
        return directory.list();
    }

    @ExceptionHandler(D12WriterDatabaseGuard.Rejected.class)
    ProblemDetail databaseUnavailable() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "The category directory is unavailable.");
    }
}
