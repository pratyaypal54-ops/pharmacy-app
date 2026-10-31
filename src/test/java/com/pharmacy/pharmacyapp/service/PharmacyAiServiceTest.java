package com.pharmacy.pharmacyapp.service;

import com.pharmacy.pharmacyapp.dto.AiChatRequest;
import com.pharmacy.pharmacyapp.dto.AiChatResponse;
import com.pharmacy.pharmacyapp.model.DailySalesSummary;
import com.pharmacy.pharmacyapp.model.Medicine;
import com.pharmacy.pharmacyapp.model.ShopSettings;
import com.pharmacy.pharmacyapp.repository.MedicineRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PharmacyAiServiceTest {

    @Mock
    private ShopSettingsService shopSettingsService;

    @Mock
    private MedicineRepository medicineRepository;

    @Mock
    private ReportService reportService;

    @InjectMocks
    private PharmacyAiService pharmacyAiService;

    private ShopSettings defaultSettings;

    @BeforeEach
    void setUp() {
        defaultSettings = new ShopSettings();
        defaultSettings.setShopName("PharmCare Test Pharmacy");
        defaultSettings.setOpeningTime("08:00 AM");
        defaultSettings.setClosingTime("10:30 PM");
        defaultSettings.setOwnerName("Dr. Sharma");
        defaultSettings.setOwnerPhone("+91 98765 00001");
        defaultSettings.setStaffPhone("+91 98765 00002");
        defaultSettings.setBusinessEmail("test@pharmcare.local");
        defaultSettings.setShopAddress("123 Main Market");
        defaultSettings.setLandmark("Near Central Bus Stand");
        defaultSettings.setWhatsappNumber("+91 98765 00001");
        defaultSettings.setAiAssistantEnabled(true);
        defaultSettings.setGeminiApiKey(""); // Tests offline engine by default

        when(shopSettingsService.getSettings()).thenReturn(defaultSettings);
    }

    @Test
    void testShopTimingsQuery() {
        AiChatRequest request = new AiChatRequest();
        request.setMessage("What are your opening and closing timings?");
        request.setContextRole("CUSTOMER");

        AiChatResponse response = pharmacyAiService.processChat(request, null);

        assertNotNull(response);
        assertTrue(response.isSuccess());
        assertEquals("SHOP_INFO", response.getIntent());
        assertTrue(response.getReply().contains("08:00 AM"));
        assertTrue(response.getReply().contains("10:30 PM"));
        assertTrue(response.getReply().contains("PharmCare Test Pharmacy"));
    }

    @Test
    void testShopContactQuery() {
        AiChatRequest request = new AiChatRequest();
        request.setMessage("What is the owner number and staff phone?");
        request.setContextRole("CUSTOMER");

        AiChatResponse response = pharmacyAiService.processChat(request, null);

        assertNotNull(response);
        assertTrue(response.isSuccess());
        assertEquals("SHOP_INFO", response.getIntent());
        assertTrue(response.getReply().contains("+91 98765 00001"));
        assertTrue(response.getReply().contains("+91 98765 00002"));
        assertTrue(response.getReply().contains("test@pharmcare.local"));
    }

    @Test
    void testSymptomGuidanceWithMandatoryMedicalDisclaimer() {
        AiChatRequest request = new AiChatRequest();
        request.setMessage("I have a high fever and headache, what medicine is good?");
        request.setContextRole("CUSTOMER");

        Medicine paracetamol = new Medicine();
        paracetamol.setId(1L);
        paracetamol.setName("Dolo 650");
        paracetamol.setCategory("Analgesic / Antipyretic");
        paracetamol.setComposition("Paracetamol 650mg");
        paracetamol.setSellingPrice(30.0);
        paracetamol.setQuantity(20);
        paracetamol.setUnitType("Strip");

        when(medicineRepository.searchMedicines(any())).thenReturn(List.of(paracetamol));

        AiChatResponse response = pharmacyAiService.processChat(request, null);

        assertNotNull(response);
        assertTrue(response.isSuccess());
        assertEquals("SYMPTOM_GUIDE", response.getIntent());
        assertTrue(response.getReply().contains("Paracetamol"));
        assertTrue(response.getReply().contains("Dolo 650"));

        // MANDATORY MEDICAL DISCLAIMER CHECK
        assertNotNull(response.getDisclaimer(), "Medical disclaimer MUST be present in health recommendations!");
        assertTrue(response.getDisclaimer().contains("DISCLAIMER"));
        assertTrue(response.getDisclaimer().contains("doctor") || response.getDisclaimer().contains("physician"));
    }

    @Test
    void testStaffLowStockQuery() {
        Authentication auth = new UsernamePasswordAuthenticationToken(
                "admin", "password", List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));

        AiChatRequest request = new AiChatRequest();
        request.setMessage("Show me all low stock medicines");
        request.setContextRole("STAFF");

        Medicine lowMed = new Medicine();
        lowMed.setId(2L);
        lowMed.setName("Amoxicillin 500mg");
        lowMed.setQuantity(3);
        lowMed.setPackSize(10);
        lowMed.setRackLocation("Rack B-2");

        when(medicineRepository.findLowStockMedicines()).thenReturn(List.of(lowMed));

        AiChatResponse response = pharmacyAiService.processChat(request, auth);

        assertNotNull(response);
        assertTrue(response.isSuccess());
        assertEquals("STOCK_REPORT", response.getIntent());
        assertTrue(response.getReply().contains("Amoxicillin 500mg"));
        assertTrue(response.getReply().contains("Rack B-2"));
    }

    @Test
    void testStaffTodaySalesAndProfitQuery() {
        Authentication auth = new UsernamePasswordAuthenticationToken(
                "admin", "password", List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));

        AiChatRequest request = new AiChatRequest();
        request.setMessage("What is today's sales and profit?");
        request.setContextRole("STAFF");

        DailySalesSummary summary = new DailySalesSummary();
        summary.setDate(LocalDate.now());
        summary.setTotalItemsSold(45);
        summary.setTotalRevenue(3250.0);
        summary.setTotalProfit(980.0);
        summary.setTransactions(Collections.emptyList());
        summary.setInvoiceGroups(Collections.emptyList());

        when(reportService.getSummaryForDate(LocalDate.now())).thenReturn(summary);

        AiChatResponse response = pharmacyAiService.processChat(request, auth);

        assertNotNull(response);
        assertTrue(response.isSuccess());
        assertEquals("SALES_REPORT", response.getIntent());
        assertTrue(response.getReply().contains("3250.00"));
        assertTrue(response.getReply().contains("980.00"));
    }

    @Test
    void testBeginnerTutorialGuide() {
        Authentication auth = new UsernamePasswordAuthenticationToken(
                "staff", "password", List.of(new SimpleGrantedAuthority("ROLE_STAFF")));

        AiChatRequest request = new AiChatRequest();
        request.setMessage("How do I operate this app? Show beginner tutorial");
        request.setContextRole("STAFF");

        AiChatResponse response = pharmacyAiService.processChat(request, auth);

        assertNotNull(response);
        assertTrue(response.isSuccess());
        assertEquals("TUTORIAL", response.getIntent());
        assertTrue(response.getReply().contains("Billing Desk"));
        assertTrue(response.getReply().contains("Purchase Stock"));
        assertTrue(response.getReply().contains("Edit Stock"));
    }
}
