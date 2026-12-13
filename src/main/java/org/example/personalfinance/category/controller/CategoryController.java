package org.example.personalfinance.category.controller;

import org.example.personalfinance.category.entity.Category;
import org.example.personalfinance.category.service.CategoryService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@Controller
@RequestMapping("/categories")
public class CategoryController {

    private final CategoryService categoryService;

    public CategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @GetMapping
    public String list(Authentication auth, Model model) {
        Long userId = getCurrentUserId(auth);
        List<Category> categories = categoryService.findByUserId(userId);
        model.addAttribute("categories", categories);
        return "categories/list";
    }

    @PostMapping
    public String create(Authentication auth,
                         @RequestParam String name,
                         @RequestParam String direction) {
        Long userId = getCurrentUserId(auth);
        categoryService.create(userId, name, direction);
        return "redirect:/categories";
    }

    @PutMapping("/{id}")
    public String update(@PathVariable Long id,
                         Authentication auth,
                         @RequestParam String name,
                         @RequestParam String direction) {
        Long userId = getCurrentUserId(auth);
        categoryService.update(id, userId, name, direction);
        return "redirect:/categories";
    }

    @DeleteMapping("/{id}")
    public String delete(@PathVariable Long id, Authentication auth) {
        Long userId = getCurrentUserId(auth);
        categoryService.delete(id, userId);
        return "redirect:/categories";
    }

    private Long getCurrentUserId(Authentication auth) {
        // TODO: resolve userId from SecurityContext
        return 1L;
    }
}
