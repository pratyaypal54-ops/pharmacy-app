package com.pharmacy.pharmacyapp.controller;

import com.pharmacy.pharmacyapp.model.ShopSettings;
import com.pharmacy.pharmacyapp.service.ShopSettingsService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

@ControllerAdvice
public class GlobalSecurityModelAdvice {

    private final ShopSettingsService shopSettingsService;

    @Autowired
    public GlobalSecurityModelAdvice(ShopSettingsService shopSettingsService) {
        this.shopSettingsService = shopSettingsService;
    }

    @ModelAttribute("isOwner")
    public boolean isOwner(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return false;
        }
        return authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    @ModelAttribute("isStaff")
    public boolean isStaff(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return false;
        }
        return authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_STAFF".equals(a.getAuthority()));
    }

    @ModelAttribute("currentUsername")
    public String currentUsername(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return null;
        }
        return authentication.getName();
    }

    @ModelAttribute("shopSettings")
    public ShopSettings shopSettings() {
        try {
            return shopSettingsService.getSettings();
        } catch (Exception e) {
            return new ShopSettings();
        }
    }
}
