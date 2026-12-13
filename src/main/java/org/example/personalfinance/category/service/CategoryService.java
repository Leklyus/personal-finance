package org.example.personalfinance.category.service;

import org.example.personalfinance.category.entity.Category;
import org.example.personalfinance.category.entity.Category.Direction;
import org.example.personalfinance.category.repository.CategoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Optional;

@Service
public class CategoryService {

    private final CategoryRepository categoryRepository;

    public CategoryService(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    @Transactional
    public Category create(Long userId, String name, String direction) {
        if (direction != null && !direction.equals("INCOME") && !direction.equals("EXPENSE")) {
            throw new IllegalArgumentException("Invalid direction: " + direction);
        }
        Category category = new Category();
        category.setUserId(userId);
        category.setName(name);
        category.setDirection(direction);
        return categoryRepository.save(category);
    }

    @Transactional(readOnly = true)
    public List<Category> findByUserId(Long userId) {
        return categoryRepository.findByUserIdOrderByCreatedAtDesc(userId);
    }

    @Transactional(readOnly = true)
    public Optional<Category> findByIdAndUser(Long id, Long userId) {
        return categoryRepository.findByIdAndUserId(id, userId);
    }

    @Transactional
    public Category update(Long id, Long userId, String name, String direction) {
        Category category = categoryRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new IllegalArgumentException("Category not found"));
        category.setName(name);
        category.setDirection(direction);
        return categoryRepository.save(category);
    }

    @Transactional
    public void delete(Long id, Long userId) {
        Category category = categoryRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new IllegalArgumentException("Category not found"));
        if (!category.getOperations().isEmpty()) {
            throw new IllegalStateException("Cannot delete category with existing operations");
        }
        categoryRepository.delete(category);
    }
}
