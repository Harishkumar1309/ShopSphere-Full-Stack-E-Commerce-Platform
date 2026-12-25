package com.cart.ecom_proj.service;

import com.cart.ecom_proj.dto.ApiDtos.CategoryView;
import com.cart.ecom_proj.model.Category;
import com.cart.ecom_proj.repo.CategoryRepo;
import com.cart.ecom_proj.repo.ProductRepo;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class CategoryManagementService implements ApplicationRunner {
    private final CategoryRepo categoryRepo;
    private final ProductRepo productRepo;

    public CategoryManagementService(CategoryRepo categoryRepo, ProductRepo productRepo) {
        this.categoryRepo = categoryRepo;
        this.productRepo = productRepo;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        productRepo.findDistinctCategories().forEach(name -> {
            Category category = categoryRepo.findByNameIgnoreCase(name)
                    .orElseGet(() -> categoryRepo.save(new Category(name)));
            productRepo.linkProductsToCategory(category, name);
        });
    }

    @Transactional(readOnly = true)
    public List<CategoryView> list() {
        return categoryRepo.findAll().stream()
                .sorted((first, second) -> first.getName().compareToIgnoreCase(second.getName()))
                .map(category -> new CategoryView(category.getId(), category.getName()))
                .toList();
    }

    @Transactional
    public CategoryView create(String name) {
        String normalized = normalize(name);
        if (categoryRepo.existsByNameIgnoreCase(normalized)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That category already exists.");
        }
        return toView(categoryRepo.save(new Category(normalized)));
    }

    @Transactional
    public CategoryView rename(Long id, String name) {
        Category category = requireCategoryForUpdate(id);
        String normalized = normalize(name);
        if (categoryRepo.findByNameIgnoreCase(normalized)
                .filter(existing -> !existing.getId().equals(id))
                .isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That category already exists.");
        }
        category.setName(normalized);
        categoryRepo.save(category);
        productRepo.renameCategoryByEntityId(id, normalized);
        return toView(category);
    }

    @Transactional
    public void delete(Long id) {
        Category category = requireCategoryForUpdate(id);
        if (productRepo.countByCategoryEntity_Id(id) > 0
                || productRepo.countByCategoryIgnoreCase(category.getName()) > 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Move or remove products in this category before deleting it."
            );
        }
        categoryRepo.delete(category);
    }

    private Category requireCategoryForUpdate(Long id) {
        return categoryRepo.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Category not found."));
    }

    private static String normalize(String name) {
        String normalized = name.trim().replaceAll("\\s+", " ");
        if (normalized.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Category name is required.");
        }
        return normalized;
    }

    private static CategoryView toView(Category category) {
        return new CategoryView(category.getId(), category.getName());
    }
}
