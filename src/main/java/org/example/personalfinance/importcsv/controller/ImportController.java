package org.example.personalfinance.importcsv.controller;

import org.example.personalfinance.account.service.AccountService;
import org.example.personalfinance.category.service.CategoryService;
import org.example.personalfinance.importcsv.repository.ImportBatchRepository;
import org.example.personalfinance.importcsv.service.ImportService;
import org.example.personalfinance.security.CurrentUserService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Controller
@RequestMapping("/import")
public class ImportController {

    private final ImportService importService;
    private final AccountService accountService;
    private final CategoryService categoryService;
    private final ImportBatchRepository importBatchRepository;
    private final CurrentUserService currentUserService;

    public ImportController(ImportService importService,
                            AccountService accountService,
                            CategoryService categoryService,
                            ImportBatchRepository importBatchRepository,
                            CurrentUserService currentUserService) {
        this.importService = importService;
        this.accountService = accountService;
        this.categoryService = categoryService;
        this.importBatchRepository = importBatchRepository;
        this.currentUserService = currentUserService;
    }

    @GetMapping
    public String form(Authentication auth, Model model) {
        Long userId = currentUserService.requireUserId(auth);
        model.addAttribute("accounts", accountService.findByUserId(userId));
        model.addAttribute("categories", categoryService.findByUserId(userId));
        return "import";
    }

    @PostMapping
    public String importCsv(@RequestParam Long accountId,
                            @RequestParam Long categoryId,
                            @RequestParam("file") MultipartFile file,
                            Authentication auth,
                            Model model,
                            RedirectAttributes redirectAttributes) {
        Long userId = currentUserService.requireUserId(auth);
        if (file == null || file.isEmpty()) {
            redirectAttributes.addFlashAttribute("error", "Выберите файл CSV");
            return "redirect:/import";
        }
        try {
            String content = new String(file.getBytes(), StandardCharsets.UTF_8);
            ImportService.ImportResult result =
                    importService.importCsv(userId, accountId, categoryId, file.getOriginalFilename(), content);
            model.addAttribute("result", result);
            return "import/result";
        } catch (IOException e) {
            redirectAttributes.addFlashAttribute("error", "Ошибка чтения файла: " + e.getMessage());
            return "redirect:/import";
        } catch (RuntimeException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
            return "redirect:/import";
        }
    }

    @GetMapping("/history")
    public String history(Authentication auth, Model model) {
        Long userId = currentUserService.requireUserId(auth);
        model.addAttribute("batches", importBatchRepository.findByUserIdOrderByImportedAtDesc(userId));
        return "import/history";
    }
}
