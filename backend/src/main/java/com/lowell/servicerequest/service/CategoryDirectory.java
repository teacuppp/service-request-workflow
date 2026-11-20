package com.lowell.servicerequest.service;

import com.lowell.servicerequest.repository.CategoryRepository;
import com.lowell.servicerequest.security.CurrentActorProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Profile(D12WriterDatabaseGuard.PROFILE)
public class CategoryDirectory {
    private final CategoryRepository categories;
    private final DatabaseGuard guard;
    private final CurrentActorProvider actors;

    public CategoryDirectory(CategoryRepository categories, DatabaseGuard guard, CurrentActorProvider actors) {
        this.categories = categories;
        this.guard = guard;
        this.actors = actors;
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> list() {
        actors.requireCurrentActor();
        guard.requireIsolatedDatabase();
        return categories.findAllByOrderByNameAscIdAsc().stream()
                .map(category -> new CategoryResponse(category.getId(), category.getName()))
                .toList();
    }

    public record CategoryResponse(Long id, String name) {}
}
