package com.pharmacy.pharmacyapp.service;

import com.pharmacy.pharmacyapp.model.ShopSettings;
import com.pharmacy.pharmacyapp.repository.ShopSettingsRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ShopSettingsService {

    private final ShopSettingsRepository shopSettingsRepository;

    @Autowired
    public ShopSettingsService(ShopSettingsRepository shopSettingsRepository) {
        this.shopSettingsRepository = shopSettingsRepository;
    }

    public synchronized ShopSettings getSettings() {
        return shopSettingsRepository.findFirstByOrderByIdAsc()
                .orElseGet(() -> {
                    ShopSettings defaultSettings = new ShopSettings();
                    return shopSettingsRepository.save(defaultSettings);
                });
    }

    @Transactional
    public ShopSettings updateSettings(ShopSettings updated) {
        ShopSettings current = getSettings();
        if (updated.getShopName() != null && !updated.getShopName().isBlank()) {
            current.setShopName(updated.getShopName().trim());
        }
        if (updated.getTagLine() != null) current.setTagLine(updated.getTagLine().trim());
        if (updated.getOwnerName() != null) current.setOwnerName(updated.getOwnerName().trim());
        if (updated.getOwnerPhone() != null) current.setOwnerPhone(updated.getOwnerPhone().trim());
        if (updated.getStaffPhone() != null) current.setStaffPhone(updated.getStaffPhone().trim());
        if (updated.getBusinessEmail() != null) current.setBusinessEmail(updated.getBusinessEmail().trim());
        if (updated.getShopAddress() != null) current.setShopAddress(updated.getShopAddress().trim());
        if (updated.getLandmark() != null) current.setLandmark(updated.getLandmark().trim());
        if (updated.getOpeningTime() != null) current.setOpeningTime(updated.getOpeningTime().trim());
        if (updated.getClosingTime() != null) current.setClosingTime(updated.getClosingTime().trim());
        if (updated.getWorkingDays() != null) current.setWorkingDays(updated.getWorkingDays().trim());
        if (updated.getEmergencyNote() != null) current.setEmergencyNote(updated.getEmergencyNote().trim());
        if (updated.getDrugLicenseNumber() != null) current.setDrugLicenseNumber(updated.getDrugLicenseNumber().trim());
        if (updated.getGstin() != null) current.setGstin(updated.getGstin().trim());
        if (updated.getWhatsappNumber() != null) current.setWhatsappNumber(updated.getWhatsappNumber().trim());
        if (updated.getGeminiApiKey() != null) current.setGeminiApiKey(updated.getGeminiApiKey().trim());
        if (updated.getGeminiModel() != null && !updated.getGeminiModel().isBlank()) {
            current.setGeminiModel(updated.getGeminiModel().trim());
        }
        if (updated.getAiAssistantEnabled() != null) {
            current.setAiAssistantEnabled(updated.getAiAssistantEnabled());
        }
        return shopSettingsRepository.save(current);
    }
}
