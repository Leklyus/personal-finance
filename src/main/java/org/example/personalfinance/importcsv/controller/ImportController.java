package org.example.personalfinance.importcsv.controller;

import org.example.personalfinance.importcsv.service.ImportService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;

@Controller
@RequestMapping("/import")
public class ImportController {

    private final ImportService importService;

    public ImportController(ImportService importService) {
        this.importService = importService;
    }

    @PostMapping
    public String importCsv(@RequestParam Long accountId,
                            @RequestParam("file") MultipartFile file,
                            Authentication auth,
                            Model model) {
        try {
            Long userId = getCurrentUserId(auth);
            String content = new String(file.getBytes());
            ImportService.ImportResult result = importService.importCsv(userId, accountId, file.getOriginalFilename(), content);
            model.addAttribute("result", result);
            return "import/result";
        } catch (IOException e) {
            model.addAttribute("error", "Ошибка чтения файла: " + e.getMessage());
            return "import";
        }
    }

    @GetMapping("/history")
    public String history(Authentication auth, Model model) {
        Long userId = getCurrentUserId(auth);
        // TODO: load import history
        return "import/history";
    }

    private Long getCurrentUserId(Authentication auth) {
        // TODO: resolve userId from SecurityContext
        return 1L;
    }
}
