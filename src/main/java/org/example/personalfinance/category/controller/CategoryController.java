package org.example.personalfinance.category.controller;

import org.example.personalfinance.category.entity.Category;
import org.example.personalfinance.category.service.CategoryService;
import org.example.personalfinance.security.CurrentUserService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import java.util.List;

@Controller
@RequestMapping("/categories")
public class CategoryController {

    private final CategoryService categoryService;
    private final CurrentUserService currentUserService;

    public CategoryController(CategoryService categoryService,
                              CurrentUserService currentUserService) {
        this.categoryService = categoryService;
        this.currentUserService = currentUserService;
    }

    @GetMapping
    public String list(Authentication auth, Model model) {
        Long userId = currentUserService.requireUserId(auth);
        List<Category> categories = categoryService.findByUserId(userId);
        model.addAttribute("categories", categories);
        return "categories/list";
    }

    @PostMapping
    public String create(Authentication auth,
                         @RequestParam String name,
                         RedirectAttributes redirectAttributes) {
        Long userId = currentUserService.requireUserId(auth);
        try {
            categoryService.create(userId, name);
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/categories";
    }

    @PutMapping("/{id}")
    public String update(@PathVariable Long id,
                         Authentication auth,
                         @RequestParam String name) {
        Long userId = currentUserService.requireUserId(auth);
        categoryService.update(id, userId, name);
        return "redirect:/categories";
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id,
                         Authentication auth,
                         RedirectAttributes redirectAttributes) {
        Long userId = currentUserService.requireUserId(auth);
        try {
            categoryService.delete(id, userId);
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/categories";
    }
}
