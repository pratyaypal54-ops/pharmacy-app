package com.pharmacy.pharmacyapp.controller;

import com.pharmacy.pharmacyapp.dto.AiChatRequest;
import com.pharmacy.pharmacyapp.dto.AiChatResponse;
import com.pharmacy.pharmacyapp.model.ShopSettings;
import com.pharmacy.pharmacyapp.service.PharmacyAiService;
import com.pharmacy.pharmacyapp.service.ShopSettingsService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Map;

@Controller
@RequestMapping("/admin/settings")
public class SettingsController {

    private final ShopSettingsService shopSettingsService;
    private final PharmacyAiService pharmacyAiService;

    @Autowired
    public SettingsController(ShopSettingsService shopSettingsService,
                              PharmacyAiService pharmacyAiService) {
        this.shopSettingsService = shopSettingsService;
        this.pharmacyAiService = pharmacyAiService;
    }

    @GetMapping
    public String showSettings(Model model) {
        model.addAttribute("settings", shopSettingsService.getSettings());
        return "admin/settings";
    }

    @PostMapping
    public String updateSettings(@ModelAttribute ShopSettings updatedSettings,
                                 RedirectAttributes redirectAttributes) {
        shopSettingsService.updateSettings(updatedSettings);
        redirectAttributes.addFlashAttribute("success", "Pharmacy shop details and AI settings updated successfully!");
        return "redirect:/admin/settings";
    }

    @PostMapping("/test-ai")
    @ResponseBody
    public ResponseEntity<?> testAi(Authentication authentication) {
        long start = System.currentTimeMillis();
        AiChatRequest req = new AiChatRequest();
        req.setMessage("Test connection: What are our store hours?");
        req.setContextRole("STAFF");
        AiChatResponse response = pharmacyAiService.processChat(req, authentication);
        long duration = System.currentTimeMillis() - start;

        return ResponseEntity.ok(Map.of(
                "success", response.isSuccess(),
                "modelUsed", response.getModelUsed(),
                "durationMs", duration,
                "sampleReply", response.getReply()
        ));
    }
}
