package com.pharmacy.pharmacyapp.controller;

import com.pharmacy.pharmacyapp.dto.AiChatRequest;
import com.pharmacy.pharmacyapp.dto.AiChatResponse;
import com.pharmacy.pharmacyapp.model.ShopSettings;
import com.pharmacy.pharmacyapp.service.PharmacyAiService;
import com.pharmacy.pharmacyapp.service.ShopSettingsService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/ai")
public class AiAssistantController {

    private final PharmacyAiService pharmacyAiService;
    private final ShopSettingsService shopSettingsService;

    @Autowired
    public AiAssistantController(PharmacyAiService pharmacyAiService,
                                 ShopSettingsService shopSettingsService) {
        this.pharmacyAiService = pharmacyAiService;
        this.shopSettingsService = shopSettingsService;
    }

    @PostMapping(value = "/chat", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AiChatResponse> chat(@RequestBody AiChatRequest request,
                                               Authentication authentication) {
        AiChatResponse response = pharmacyAiService.processChat(request, authentication);
        return ResponseEntity.ok(response);
    }

    @GetMapping(value = "/shop-info", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> getPublicShopInfo() {
        ShopSettings settings = shopSettingsService.getSettings();
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("shopName", settings.getShopName());
        info.put("tagLine", settings.getTagLine());
        info.put("openingTime", settings.getOpeningTime());
        info.put("closingTime", settings.getClosingTime());
        info.put("workingDays", settings.getWorkingDays());
        info.put("emergencyNote", settings.getEmergencyNote());
        info.put("ownerName", settings.getOwnerName());
        info.put("ownerPhone", settings.getOwnerPhone());
        info.put("staffPhone", settings.getStaffPhone());
        info.put("businessEmail", settings.getBusinessEmail());
        info.put("address", settings.getShopAddress());
        info.put("landmark", settings.getLandmark());
        info.put("whatsappNumber", settings.getWhatsappNumber());
        info.put("drugLicense", settings.getDrugLicenseNumber());
        info.put("gstin", settings.getGstin());
        return ResponseEntity.ok(info);
    }
}
