package org.example.personalfinance.category.service;

import org.example.personalfinance.category.entity.Category;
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
    public Category create(Long userId, String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Название категории не может быть пустым");
        }
        String trimmedName = name.trim();
        if (categoryRepository.existsByUserIdAndName(userId, trimmedName)) {
            throw new IllegalArgumentException("Категория с названием \"" + trimmedName + "\" уже существует");
        }
        Category category = new Category();
        category.setUserId(userId);
        category.setName(trimmedName);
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
    public Category update(Long id, Long userId, String name) {
        Category category = categoryRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new IllegalArgumentException("Category not found"));
        category.setName(name);
        return categoryRepository.save(category);
    }

    @Transactional
    public void delete(Long id, Long userId) {
        Category category = categoryRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new IllegalArgumentException("Category not found"));
        if (!category.getOperations().isEmpty()) {
            throw new IllegalStateException("Нельзя удалить категорию с операциями");
        }
        categoryRepository.delete(category);
    }
}
