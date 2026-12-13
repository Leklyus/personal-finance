package org.example.personalfinance.security;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Добавляет имя текущего пользователя в модель всех страниц,
 * чтобы его можно было показать в шапке.
 */
@ControllerAdvice
public class CurrentUserAdvice {

    @ModelAttribute("currentUserEmail")
    public String currentUserEmail(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return null;
        }
        return authentication.getName();
    }
}
