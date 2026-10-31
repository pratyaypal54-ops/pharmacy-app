package com.pharmacy.pharmacyapp.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "shop_settings")
@Getter
@Setter
@NoArgsConstructor
public class ShopSettings {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String shopName = "PharmCare Pharmacy & Healthcare";

    private String tagLine = "Your Trusted Local Neighborhood Pharmacy";

    private String ownerName = "Pratyush (Pharmacist & Store Manager)";

    private String ownerPhone = "+91 98765 43210";

    private String staffPhone = "+91 98765 12340";

    private String businessEmail = "care@pharmcare.local";

    @Column(columnDefinition = "varchar(500) default ''")
    private String shopAddress = "Shop No. 4, City Care Plaza, Main Market Road";

    private String landmark = "Opposite Metro Station Gate 2";

    private String openingTime = "08:00 AM";

    private String closingTime = "10:30 PM";

    private String workingDays = "Monday to Sunday (Open 7 Days a week)";

    private String emergencyNote = "24x7 Emergency on-call urgent medicine delivery available";

    private String drugLicenseNumber = "DL-20B/21B-2024-99881";

    private String gstin = "07AAAAA0000A1Z5";

    private String whatsappNumber = "+91 98765 43210";

    // Google Gemini AI Configuration
    @Column(columnDefinition = "varchar(255) default ''")
    private String geminiApiKey = "";

    @Column(columnDefinition = "varchar(100) default 'gemini-1.5-flash'")
    private String geminiModel = "gemini-1.5-flash";

    private Boolean aiAssistantEnabled = true;

    public String getCleanWhatsappNumber() {
        if (whatsappNumber == null) return "";
        return whatsappNumber.replaceAll("[^0-9]", "");
    }
}
