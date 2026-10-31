package com.pharmacy.pharmacyapp.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pharmacy.pharmacyapp.dto.AiChatRequest;
import com.pharmacy.pharmacyapp.dto.AiChatResponse;
import com.pharmacy.pharmacyapp.model.DailySalesSummary;
import com.pharmacy.pharmacyapp.model.Medicine;
import com.pharmacy.pharmacyapp.model.ShopSettings;
import com.pharmacy.pharmacyapp.repository.MedicineRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class PharmacyAiService {

    private final ShopSettingsService shopSettingsService;
    private final MedicineRepository medicineRepository;
    private final ReportService reportService;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    @Value("${gemini.api.key:}")
    private String configuredGeminiKey;

    @Autowired
    public PharmacyAiService(ShopSettingsService shopSettingsService,
                             MedicineRepository medicineRepository,
                             ReportService reportService) {
        this.shopSettingsService = shopSettingsService;
        this.medicineRepository = medicineRepository;
        this.reportService = reportService;
        this.objectMapper = new ObjectMapper();
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    public AiChatResponse processChat(AiChatRequest request, Authentication authentication) {
        if (request == null || request.getMessage() == null || request.getMessage().isBlank()) {
            return AiChatResponse.builder()
                    .success(false)
                    .reply("Please enter or speak a question.")
                    .modelUsed("System")
                    .build();
        }

        String message = request.getMessage().trim();
        ShopSettings settings = shopSettingsService.getSettings();

        // Determine user authority level
        boolean isAdmin = false;
        boolean isStaff = false;
        if (authentication != null && authentication.isAuthenticated() && !"anonymousUser".equals(authentication.getPrincipal())) {
            isAdmin = authentication.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
            isStaff = authentication.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_STAFF") || a.getAuthority().equals("ROLE_ADMIN"));
        }

        // If client explicitly requested CUSTOMER context (e.g. from customer catalog page)
        boolean customerMode = "CUSTOMER".equalsIgnoreCase(request.getContextRole()) || (!"STAFF".equalsIgnoreCase(request.getContextRole()) && !"ADMIN".equalsIgnoreCase(request.getContextRole()) && !isAdmin && !isStaff);

        // Attempt Gemini API call if key is configured
        String apiKey = getEffectiveGeminiApiKey(settings);
        if (apiKey != null && !apiKey.isBlank() && Boolean.TRUE.equals(settings.getAiAssistantEnabled())) {
            try {
                AiChatResponse geminiResponse = callGeminiApi(message, settings, apiKey, customerMode, isAdmin, isStaff);
                if (geminiResponse != null && geminiResponse.isSuccess()) {
                    return geminiResponse;
                }
            } catch (Exception e) {
                System.err.println("Gemini API call failed, falling back to embedded local intelligence engine: " + e.getMessage());
            }
        }

        // Fallback to high-performance Embedded Local Pharmacy AI Engine
        return runLocalPharmacyEngine(message, settings, customerMode, isAdmin, isStaff);
    }

    private String getEffectiveGeminiApiKey(ShopSettings settings) {
        if (settings.getGeminiApiKey() != null && !settings.getGeminiApiKey().isBlank()) {
            return settings.getGeminiApiKey().trim();
        }
        if (configuredGeminiKey != null && !configuredGeminiKey.isBlank()) {
            return configuredGeminiKey.trim();
        }
        String envKey = System.getenv("GEMINI_API_KEY");
        if (envKey != null && !envKey.isBlank()) {
            return envKey.trim();
        }
        return null;
    }

    private AiChatResponse callGeminiApi(String userMessage,
                                         ShopSettings settings,
                                         String apiKey,
                                         boolean customerMode,
                                         boolean isAdmin,
                                         boolean isStaff) throws Exception {
        String model = (settings.getGeminiModel() != null && !settings.getGeminiModel().isBlank())
                ? settings.getGeminiModel().trim()
                : "gemini-1.5-flash";

        String systemPrompt = buildSystemPrompt(settings, customerMode, isAdmin, isStaff);

        Map<String, Object> textPart = Map.of("text", systemPrompt + "\n\nUser Question: " + userMessage);
        Map<String, Object> contentObj = Map.of("parts", List.of(textPart));
        Map<String, Object> requestBody = Map.of(
                "contents", List.of(contentObj),
                "generationConfig", Map.of(
                        "temperature", 0.3,
                        "maxOutputTokens", 1200
                )
        );

        String jsonPayload = objectMapper.writeValueAsString(requestBody);
        String endpoint = "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent?key=" + apiKey;

        HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(15))
                .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                .build();

        HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() >= 200 && response.statusCode() < 300) {
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode candidates = root.path("candidates");
            if (candidates.isArray() && !candidates.isEmpty()) {
                JsonNode parts = candidates.get(0).path("content").path("parts");
                if (parts.isArray() && !parts.isEmpty()) {
                    String aiText = parts.get(0).path("text").asText("");
                    List<String> suggestions = generateContextualSuggestions(userMessage, customerMode);

                    String disclaimer = customerMode ?
                            "⚠️ Medical Disclaimer: Educational guidance only. Always consult a licensed doctor for severe or persistent conditions." : null;

                    return AiChatResponse.builder()
                            .success(true)
                            .reply(aiText)
                            .intent("GEMINI_ANSWER")
                            .suggestions(suggestions)
                            .disclaimer(disclaimer)
                            .modelUsed("Google " + model + " (Cloud LLM)")
                            .build();
                }
            }
        }

        return null;
    }

    private String buildSystemPrompt(ShopSettings settings, boolean customerMode, boolean isAdmin, boolean isStaff) {
        StringBuilder sb = new StringBuilder();
        sb.append("You are PharmCare AI Version 2.0, the highly capable, empathetic, and professional AI Assistant for '")
          .append(settings.getShopName()).append("'.\n");
        sb.append("Store Details:\n");
        sb.append("- Address: ").append(settings.getShopAddress()).append(" (Landmark: ").append(settings.getLandmark()).append(")\n");
        sb.append("- Working Hours: ").append(settings.getOpeningTime()).append(" to ").append(settings.getClosingTime())
          .append(" (").append(settings.getWorkingDays()).append(")\n");
        sb.append("- Owner Contact: ").append(settings.getOwnerName()).append(" (").append(settings.getOwnerPhone()).append(")\n");
        sb.append("- Counter/Staff Phone: ").append(settings.getStaffPhone()).append("\n");
        sb.append("- Business Email: ").append(settings.getBusinessEmail()).append("\n");
        sb.append("- WhatsApp Orders: ").append(settings.getWhatsappNumber()).append("\n");
        sb.append("- Emergency: ").append(settings.getEmergencyNote()).append("\n");
        sb.append("- Drug License: ").append(settings.getDrugLicenseNumber()).append(" | GSTIN: ").append(settings.getGstin()).append("\n\n");

        if (customerMode) {
            sb.append("ROLE: Customer Health & Store Guide.\n");
            sb.append("RULES FOR CUSTOMERS:\n");
            sb.append("1. Answer questions about store timings, phone numbers, location, delivery, and services clearly and warmly.\n");
            sb.append("2. When asked about health symptoms or problems (like fever, cough, acidity, pain), suggest common Over-The-Counter (OTC) molecules or generic formulations.\n");
            sb.append("3. MANDATORY DISCLAIMER: Every symptom/medicine recommendation MUST include a prominent, caring disclaimer that this is educational advice only and they must consult a licensed physician/doctor for persistent symptoms, severe pain, child dosage, or prescription medications.\n");
            sb.append("4. Never recommend prescription-only medications (Schedule H/H1, antibiotics, psychiatric, steroids) without explicitly noting that a valid physical doctor prescription is strictly required by Indian pharmacy law.\n");
            sb.append("5. DO NOT reveal confidential pharmacy business financials (buying price, profit margin, supplier cost) to customers.\n");
        } else {
            sb.append("ROLE: Pharmacy Staff & Owner Operational Copilot.\n");
            sb.append("You assist the pharmacy team with inventory management, stock alerts, shelf locations, sales summaries, and step-by-step guidance.\n");
            sb.append("Explain software features simply so anyone with minimal computer knowledge can operate the pharmacy smoothly.\n");
            if (isAdmin) {
                sb.append("User is the STORE OWNER (Admin). You may discuss revenue, profit margins, staff management, and financial summaries.\n");
            } else {
                sb.append("User is STORE STAFF (Cashier). Focus on dispensing, billing, stock search, shelf locations, and inward intake.\n");
            }
        }

        // Include snapshot of real catalog context
        List<Medicine> lowStock = medicineRepository.findLowStockMedicines();
        long totalCount = medicineRepository.count();
        sb.append("\nLive Inventory Snapshot:\n");
        sb.append("- Total Medicines in Catalog: ").append(totalCount).append("\n");
        sb.append("- Low Stock Alerts: ").append(lowStock.size()).append(" items\n");

        return sb.toString();
    }

    // =========================================================================
    // EMBEDDED LOCAL PHARMACY INTELLIGENCE ENGINE (0ms, 100% Offline Capable)
    // =========================================================================
    public AiChatResponse runLocalPharmacyEngine(String message,
                                                 ShopSettings settings,
                                                 boolean customerMode,
                                                 boolean isAdmin,
                                                 boolean isStaff) {
        String lower = message.toLowerCase().trim();
        String normalized = lower.replace("'", "").replace("’", "");

        // 1. SHOP HOURS & TIMINGS
        if (matchesAny(normalized, "opening time", "closing time", "open time", "close time", "timings", "hours", "when do you open", "when do you close", "working hours", "is the shop open", "sunday")) {
            String reply = String.format(
                    "### ⏰ **%s - Store Timings & Hours**\n\n" +
                    "- **Operating Hours:** %s to %s\n" +
                    "- **Working Days:** %s\n" +
                    "- **Emergency Support:** %s\n\n" +
                    "📍 **Location:** %s (Landmark: %s)\n\n" +
                    "Need urgent medicines outside standard hours? Call our emergency counter: **%s**.",
                    settings.getShopName(), settings.getOpeningTime(), settings.getClosingTime(),
                    settings.getWorkingDays(), settings.getEmergencyNote(),
                    settings.getShopAddress(), settings.getLandmark(), settings.getStaffPhone()
            );
            return buildResponse(reply, "SHOP_INFO",
                    List.of("How to order on WhatsApp?", "Shop contact numbers", "Find fever medicine", "Shop Address"),
                    null, "PharmCare Local Medical Engine (Offline)");
        }

        // 2. SHOP CONTACTS (Owner, Staff, Phone, Email)
        if (matchesAny(normalized, "contact", "phone", "mobile", "number", "owner number", "staff number", "call", "email", "business email", "mail")) {
            String reply = String.format(
                    "### 📞 **Contact Information - %s**\n\n" +
                    "Feel free to reach out to our pharmacy team for medicine inquiries, prescriptions, or urgent delivery:\n\n" +
                    "- **Owner / Manager (%s):** [%s](tel:%s)\n" +
                    "- **Billing Desk & Staff Counter:** [%s](tel:%s)\n" +
                    "- **WhatsApp Prescription Orders:** [%s](https://wa.me/%s)\n" +
                    "- **Business Email:** [%s](mailto:%s)\n\n" +
                    "**Store Address:**\n" +
                    "%s\n" +
                    "*(Landmark: %s)*\n\n" +
                    "**Drug License:** `%s` | **GSTIN:** `%s`",
                    settings.getShopName(),
                    settings.getOwnerName(), settings.getOwnerPhone(), sanitizePhone(settings.getOwnerPhone()),
                    settings.getStaffPhone(), sanitizePhone(settings.getStaffPhone()),
                    settings.getWhatsappNumber(), sanitizePhone(settings.getWhatsappNumber()),
                    settings.getBusinessEmail(), settings.getBusinessEmail(),
                    settings.getShopAddress(), settings.getLandmark(),
                    settings.getDrugLicenseNumber(), settings.getGstin()
            );
            return buildResponse(reply, "SHOP_INFO",
                    List.of("Store Opening Hours", "Home delivery details", "Search medicine catalog"),
                    null, "PharmCare Local Medical Engine (Offline)");
        }

        // 3. ADDRESS & LOCATION
        if (matchesAny(normalized, "address", "where is the shop", "where is your shop", "where is the pharmacy", "where are you", "shop location", "store location", "landmark", "directions", "how to reach")
                || (normalized.contains("where") && (normalized.contains("shop") || normalized.contains("store") || normalized.contains("pharmacy")))) {
            String reply = String.format(
                    "### 📍 **Store Location & Address**\n\n" +
                    "**%s** is conveniently located at:\n\n" +
                    "> **%s**  \n" +
                    "> **Landmark:** %s\n\n" +
                    "- **Counter Assistance:** %s\n" +
                    "- **Hours:** %s – %s (%s)\n\n" +
                    "We offer quick counter pickup and local doorstep delivery for prescriptions via WhatsApp (%s).",
                    settings.getShopName(), settings.getShopAddress(), settings.getLandmark(),
                    settings.getStaffPhone(), settings.getOpeningTime(), settings.getClosingTime(),
                    settings.getWorkingDays(), settings.getWhatsappNumber()
            );
            return buildResponse(reply, "SHOP_INFO",
                    List.of("Store Timings", "Contact Owner / Staff", "Search medicine price"),
                    null, "PharmCare Local Medical Engine (Offline)");
        }

        // 4. HOME DELIVERY & WHATSAPP ORDERS
        if (matchesAny(normalized, "delivery", "home delivery", "whatsapp", "order online", "send prescription")) {
            String reply = String.format(
                    "### 🛵 **Home Delivery & WhatsApp Orders**\n\n" +
                    "Yes, **%s** offers convenient local doorstep delivery!\n\n" +
                    "**How to Order via WhatsApp:**\n" +
                    "1. Click here or message our WhatsApp: **[%s](https://wa.me/%s)**\n" +
                    "2. Send a clear photo of your doctor's prescription or the names of the medicines.\n" +
                    "3. Our pharmacist will verify stock, pack your order, and confirm delivery time.\n" +
                    "4. Pay easily via UPI (GPay, PhonePe, Paytm), Card, or Cash on Delivery.\n\n" +
                    "*Standard delivery time: Within 30 to 60 minutes locally!*",
                    settings.getShopName(), settings.getWhatsappNumber(), sanitizePhone(settings.getWhatsappNumber())
            );
            return buildResponse(reply, "SHOP_INFO",
                    List.of("Store Opening Hours", "Find medicine price", "Call Pharmacy Counter"),
                    null, "PharmCare Local Medical Engine (Offline)");
        }

        // 5. SYMPTOM / HEALTH GUIDANCE (With Mandatory Medical Disclaimer)
        String symptomResponse = matchSymptomGuidance(normalized, customerMode);
        if (symptomResponse != null) {
            String disclaimer = "⚠️ **MANDATORY MEDICAL DISCLAIMER**: This information is provided for educational and over-the-counter guidance only. It is NOT medical advice. If you experience persistent symptoms, high fever (>102°F), difficulty breathing, severe pain, child illness, or pregnancy, please consult a licensed medical doctor immediately.";
            return buildResponse(symptomResponse, "SYMPTOM_GUIDE",
                    List.of("Check store hours", "Store phone number", "Find another medicine", "Home delivery"),
                    disclaimer, "PharmCare Local Medical Engine (Offline)");
        }

        // 6. STAFF / ADMIN SPECIFIC QUERIES
        if (!customerMode) {
            // Low stock query
            if (matchesAny(normalized, "low stock", "stock alert", "reorder", "running low", "out of stock")) {
                List<Medicine> lowStockList = medicineRepository.findLowStockMedicines();
                StringBuilder sb = new StringBuilder();
                sb.append("### ⚠️ **Low Stock Reorder Report**\n\n");
                if (lowStockList.isEmpty()) {
                    sb.append("✅ **All inventory levels are healthy!** No medicines are currently below their low stock threshold.\n");
                } else {
                    sb.append(String.format("Found **%d** medicine(s) requiring restock:\n\n", lowStockList.size()));
                    sb.append("| Medicine Name | In Stock | Pack Size | Shelf Rack | Status |\n");
                    sb.append("|---|---|---|---|---|\n");
                    for (Medicine m : lowStockList.stream().limit(15).collect(Collectors.toList())) {
                        String status = m.getQuantity() <= 0 ? "🔴 Out of Stock" : "🟡 Low (" + m.getQuantity() + " left)";
                        sb.append(String.format("| **%s** | %d units | %d/pack | `%s` | %s |\n",
                                m.getName(), m.getQuantity(), m.getPackSize(), m.getRackLocation(), status));
                    }
                    if (lowStockList.size() > 15) {
                        sb.append(String.format("\n*...and %d more items.* View full list under [Dashboard](file:///admin/dashboard).\n", lowStockList.size() - 15));
                    }
                    sb.append("\n💡 **Action:** Restock via [Purchase Stock](file:///admin/add-stock).");
                }
                return buildResponse(sb.toString(), "STOCK_REPORT",
                        List.of("Today's Sales Report", "Total Stock Valuation", "Top Selling Medicines"),
                        null, "PharmCare Local Medical Engine (Offline)");
            }

            // Today's Sales & Financials
            if (matchesAny(normalized, "today sale", "todays sale", "sales today", "todays revenue", "today revenue", "profit today", "today report", "today profit", "sales and profit", "how much sale", "daily sales")
                    || (normalized.contains("today") && (normalized.contains("sale") || normalized.contains("revenue") || normalized.contains("profit")))) {
                DailySalesSummary summary = reportService.getSummaryForDate(LocalDate.now());
                StringBuilder sb = new StringBuilder();
                sb.append("### 📊 **Today's Live Sales & Revenue Summary**\n\n");
                sb.append("- **Total Units Sold:** ").append(summary.getTotalItemsSold()).append(" units\n");
                sb.append("- **Total Invoices / Bills:** ").append(summary.getInvoiceGroups().size()).append("\n");
                sb.append("- **Gross Sales Revenue:** ₹").append(String.format("%.2f", summary.getTotalRevenue())).append("\n");
                if (isAdmin) {
                    sb.append("- **Net Estimated Profit:** ₹").append(String.format("%.2f", summary.getTotalProfit())).append("\n");
                }
                sb.append("\n🔗 View full transaction details under [Reports & Invoices](file:///admin/reports?tab=sales).");
                return buildResponse(sb.toString(), "SALES_REPORT",
                        List.of("Low Stock Alerts", "Inventory Valuation", "Audit / Edit Stock"),
                        null, "PharmCare Local Medical Engine (Offline)");
            }

            // Inventory Valuation
            if (matchesAny(normalized, "valuation", "inventory value", "total value", "stock worth", "total medicines count")) {
                List<Medicine> allMeds = medicineRepository.findAll();
                long totalSkus = allMeds.size();
                long totalUnits = allMeds.stream().mapToLong(m -> m.getQuantity() != null ? m.getQuantity() : 0).sum();
                double totalBuyValue = allMeds.stream().mapToDouble(m -> {
                    int qty = m.getQuantity() != null ? m.getQuantity() : 0;
                    double buyRate = m.getPerUnitBuyingPrice();
                    return qty * buyRate;
                }).sum();
                double totalRetailValue = allMeds.stream().mapToDouble(m -> {
                    int qty = m.getQuantity() != null ? m.getQuantity() : 0;
                    double sellRate = m.getPerUnitPrice();
                    return qty * sellRate;
                }).sum();

                StringBuilder sb = new StringBuilder();
                sb.append("### 📦 **Total Inventory & Stock Valuation**\n\n");
                sb.append("- **Total Unique Medicines (SKUs):** ").append(totalSkus).append(" items\n");
                sb.append("- **Total Units in Stock:** ").append(totalUnits).append(" tablets/units\n");
                if (isAdmin) {
                    sb.append("- **Total Purchase Investment (Cost):** ₹").append(String.format("%.2f", totalBuyValue)).append("\n");
                    sb.append("- **Expected Retail Turnover:** ₹").append(String.format("%.2f", totalRetailValue)).append("\n");
                    sb.append("- **Projected Gross Inventory Margin:** ₹").append(String.format("%.2f", Math.max(0, totalRetailValue - totalBuyValue))).append("\n");
                } else {
                    sb.append("- **Stock Coverage:** Active across all shop shelves and refrigeration units.\n");
                }
                return buildResponse(sb.toString(), "INVENTORY_REPORT",
                        List.of("Low Stock Alerts", "Today's Sales Report", "How to add new stock"),
                        null, "PharmCare Local Medical Engine (Offline)");
            }

            // Step-by-step Operator tutorials (For users with less computer knowledge)
            if (matchesAny(normalized, "how to", "guide", "help me", "how do i", "tutorial", "instructions", "beginner")) {
                String reply =
                        "### 📖 **PharmCare 2.0 - Easy Step-by-Step Operator Guide**\n\n" +
                        "Here is how you can operate each fundamental pharmacy task easily:\n\n" +
                        "1. **Selling & Customer Billing:**\n" +
                        "   - Go to [Billing Desk](file:///admin/sell).\n" +
                        "   - Type the customer name or phone (optional).\n" +
                        "   - Type medicine name, pick Strip or Loose tablets, and click **Add to Cart**.\n" +
                        "   - Click **Dispense / Print Invoice** to deduct stock and record the sale!\n\n" +
                        "2. **Adding Incoming Stock / Delivery:**\n" +
                        "   - Go to [Purchase Stock](file:///admin/add-stock).\n" +
                        "   - Enter Supplier name and manifest invoice number.\n" +
                        "   - Type medicine name, quantity, buying price, and selling MRP.\n" +
                        "   - Click **Save Batch** to update stock instantly.\n\n" +
                        "3. **Finding Where a Medicine is Kept:**\n" +
                        "   - Go to [Medicine List](file:///medicines) and search. It shows the exact **Shelf / Rack location** (e.g. `Rack A-2`, `Fridge`)!\n\n" +
                        "4. **Fixing Mistaken Entries:**\n" +
                        "   - Go to [Edit Stock](file:///admin/edit) to adjust quantities or fix price typos with audit logs.\n\n" +
                        "5. **Data Protection / Backup:**\n" +
                        "   - Go to [Backup](file:///admin/backup) to download a 1-click database snapshot or PDF summary.";
                return buildResponse(reply, "TUTORIAL",
                        List.of("Billing Desk", "Purchase Stock", "Today's Sales Report", "Low Stock Alerts"),
                        null, "PharmCare Local Medical Engine (Offline)");
            }
        }

        // 7. SPECIFIC MEDICINE LOOKUP (By Name or Composition)
        String medLookup = searchMedicineInDb(normalized, customerMode);
        if (medLookup != null) {
            return buildResponse(medLookup, "MEDICINE_LOOKUP",
                    List.of("Find substitute generic", "Check store hours", "Store contact number"),
                    customerMode ? "⚠️ Consult a physician before taking any medication." : null,
                    "PharmCare Local Medical Engine (Offline)");
        }

        // 8. DEFAULT FRIENDLY RESPONSE
        String defaultReply;
        if (customerMode) {
            defaultReply = String.format(
                    "Hello! 👋 I am your **%s** AI Assistant.\n\n" +
                    "I am here to help you with:\n" +
                    "- **Symptom & Medicine Guidance:** (e.g., *'What can I take for a mild fever?'*, *'Do you have cough syrup?'*)\n" +
                    "- **Medicine Search & Availability:** (e.g., *'Do you have Paracetamol in stock?'*, *'What is the price of Dolo?'*)\n" +
                    "- **Store Information:** Opening/closing timings, staff phone, owner contact, address, or WhatsApp home delivery.\n\n" +
                    "How may I assist you today?", settings.getShopName()
            );
            return buildResponse(defaultReply, "GENERAL",
                    List.of("Store Timings & Hours", "Shop Contact Number", "Medicines for fever / cold", "Home Delivery via WhatsApp"),
                    null, "PharmCare Local Medical Engine (Offline)");
        } else {
            defaultReply =
                    "Hello! 👋 I am your **PharmCare Pro Assistant (v2.0)**.\n\n" +
                    "I can help you operate the pharmacy smoothly:\n" +
                    "- **Database Queries:** *'Show low stock items'*, *'Where is Azithromycin kept?'*, *'Inventory valuation'*\n" +
                    "- **Reports:** *'Today's sales and profit'*, *'Top selling medicines'*\n" +
                    "- **Operator Guides:** *'How to make a bill'*, *'How to add inward stock'*\n" +
                    "- **Customer Inquiries:** Timings, phone numbers, WhatsApp delivery, medicine substitutes.\n\n" +
                    "What would you like to check?";
            return buildResponse(defaultReply, "GENERAL",
                    List.of("Low Stock Alerts", "Today's Sales Report", "Inventory Valuation", "Easy Operator Guide"),
                    null, "PharmCare Local Medical Engine (Offline)");
        }
    }

    private String matchSymptomGuidance(String lower, boolean customerMode) {
        // Fever / Headache / Body ache
        if (matchesAny(lower, "fever", "headache", "body ache", "temperature", "body pain", "pyrexia", "migraine")) {
            List<Medicine> matches = findMedsMatching("paracetamol", "dolo", "calpol", "crocin");
            return formatSymptomAdvice(
                    "Fever, Headache & Body Aches",
                    "Paracetamol (Acetaminophen) 500mg or 650mg is the first-line over-the-counter medicine for reducing fever and relieving mild-to-moderate headaches and body pain.",
                    "Take with water after food. Maintain at least 4 to 6 hours between doses. Do not exceed 4,000mg total per day. Avoid combining multiple paracetamol-containing products. Stay well-hydrated and rest.",
                    matches,
                    customerMode
            );
        }

        // Acidity / Gas / Heartburn / Indigestion
        if (matchesAny(lower, "acidity", "gas", "heartburn", "indigestion", "acid reflux", "stomach burn", "bloating", "gerd")) {
            List<Medicine> matches = findMedsMatching("pantoprazole", "omeprazole", "digene", "gelusil", "ranitidine", "pan 40");
            return formatSymptomAdvice(
                    "Acidity, Heartburn & Acid Reflux",
                    "Common OTC remedies include antacid suspensions (e.g. Digene / Gelusil for immediate neutralization) or Proton Pump Inhibitors (e.g. Pantoprazole 40mg or Omeprazole 20mg for day-long acid control).",
                    "Take PPI capsules 30 minutes before breakfast on an empty stomach. Antacid liquid can be taken after meals. Avoid excessive spicy or oily foods, late-night heavy meals, and caffeine.",
                    matches,
                    customerMode
            );
        }

        // Cough / Cold / Sore Throat
        if (matchesAny(lower, "cough", "cold", "sore throat", "throat pain", "runny nose", "sneezing", "congestion", "flu")) {
            List<Medicine> matches = findMedsMatching("cetirizine", "dextromethorphan", "ambroxol", "koflet", "strepsils", "ascoril");
            return formatSymptomAdvice(
                    "Cough, Cold & Sore Throat",
                    "For dry irritating cough: Dextromethorphan syrups or soothing lozenges. For wet productive cough: Ambroxol or Guaifenesin syrups to clear mucus. For sneezing & runny nose: Cetirizine 10mg or Levocetirizine 5mg.",
                    "Practice warm saline gargles 3-4 times a day for throat relief. Inhale steam. Drink plenty of warm fluids (herbal teas, warm water). Cetirizine may cause mild drowsiness, so take it preferably at night.",
                    matches,
                    customerMode
            );
        }

        // Diarrhea / Loose Motions / Dehydration
        if (matchesAny(lower, "diarrhea", "loose motion", "stomach upset", "vomiting", "dehydration", "food poisoning")) {
            List<Medicine> matches = findMedsMatching("ors", "electral", "sporlac", "enterogermina", "zinc");
            return formatSymptomAdvice(
                    "Diarrhea, Loose Motions & Rehydration",
                    "The single most crucial step is preventing dehydration using WHO-formula Oral Rehydration Salts (ORS / Electral). Probiotics (such as Sporlac or Enterogermina) help restore healthy gut bacteria.",
                    "Mix 1 packet of ORS in exactly 1 litre of clean drinking water and sip continuously throughout the day. Avoid unprescribed antibiotic self-medication as it may aggravate viral diarrhea. Consume light foods like curd rice or banana.",
                    matches,
                    customerMode
            );
        }

        // Cuts, Wounds, Burns & Antiseptics
        if (matchesAny(lower, "wound", "cut", "burn", "scrape", "injury", "antiseptic", "bleeding", "bandage")) {
            List<Medicine> matches = findMedsMatching("betadine", "povidone", "soframycin", "dettol", "savlon", "cotton", "bandage");
            return formatSymptomAdvice(
                    "Minor Cuts, Scrapes & First Aid",
                    "Clean the wound gently under running clean water. Apply an antiseptic solution or ointment like Povidone-Iodine (Betadine 5%) or antibacterial cream (Soframycin), and cover with a sterile band-aid or gauze.",
                    "Do not apply toothpaste, ice, or butter on burns. If bleeding does not stop after firm pressure or if the cut was caused by a rusty metal object, visit a clinic promptly for a Tetanus Toxoid (TT) injection.",
                    matches,
                    customerMode
            );
        }

        // Allergies / Itching / Skin Rashes
        if (matchesAny(lower, "allergy", "allergic", "itching", "rash", "hives", "mosquito bite", "skin allergy")) {
            List<Medicine> matches = findMedsMatching("cetirizine", "levocetirizine", "calamine", "allegra", "fexofenadine");
            return formatSymptomAdvice(
                    "Allergies, Itching & Skin Rashes",
                    "Non-drowsy antihistamines like Cetirizine (10mg) or Fexofenadine/Allegra (120mg) provide systemic relief from hives, itching, and allergic flare-ups. Calamine lotion provides soothing topical relief.",
                    "Avoid scratching to prevent secondary skin infections. If you experience facial swelling, lip swelling, or difficulty breathing, this could be a severe allergic reaction (anaphylaxis) requiring emergency hospital care.",
                    matches,
                    customerMode
            );
        }

        return null;
    }

    private String formatSymptomAdvice(String title, String medicineExplanation, String careInstructions, List<Medicine> liveMeds, boolean customerMode) {
        StringBuilder sb = new StringBuilder();
        sb.append("### 🩺 **Health Guidance: ").append(title).append("**\n\n");
        sb.append(medicineExplanation).append("\n\n");
        sb.append("**💡 Care & Usage Advice:**\n").append(careInstructions).append("\n\n");

        sb.append("### 📦 **Medicines Available at Our Pharmacy:**\n");
        if (liveMeds.isEmpty()) {
            sb.append("Please visit our counter or call our pharmacist at **[+91 98765 12340](tel:+919876512340)** to confirm immediate availability.\n");
        } else {
            sb.append("| Medicine Name | Category | Retail Price | Stock Status |\n");
            sb.append("|---|---|---|---|\n");
            for (Medicine m : liveMeds.stream().limit(6).collect(Collectors.toList())) {
                String priceStr = "₹" + String.format("%.2f", m.getSellingPrice()) + " / " + m.getUnitType();
                String stockStr = m.getQuantity() > 0 ? "✅ In Stock" : "❌ Out of Stock";
                sb.append(String.format("| **%s** | %s | %s | %s |\n", m.getName(), m.getCategory(), priceStr, stockStr));
            }
        }
        return sb.toString();
    }

    private List<Medicine> findMedsMatching(String... keywords) {
        List<Medicine> results = new ArrayList<>();
        Set<Long> seenIds = new HashSet<>();
        for (String kw : keywords) {
            List<Medicine> matches = medicineRepository.searchMedicines(kw);
            for (Medicine m : matches) {
                if (seenIds.add(m.getId())) {
                    results.add(m);
                }
            }
        }
        return results;
    }

    private String searchMedicineInDb(String query, boolean customerMode) {
        // Strip common prefixes
        String clean = query.replaceAll("(?i)\\b(search|find|price of|stock of|where is|where are|do you have|available|kept|stored|located|shelf of|rack of|give me|check|is|in stock)\\b", " ")
                .replaceAll("\\s+", " ")
                .trim();

        if (clean.length() < 3) {
            return null;
        }

        List<Medicine> matches = medicineRepository.searchMedicines(clean);
        if (matches.isEmpty()) {
            return null;
        }

        StringBuilder sb = new StringBuilder();
        sb.append(String.format("### 🔍 **Medicine Search Results for '%s'**\n\n", clean));
        sb.append(String.format("Found **%d** matching item(s) in catalog:\n\n", matches.size()));

        if (customerMode) {
            sb.append("| Medicine Name | Salt / Formulation | Price | Availability |\n");
            sb.append("|---|---|---|---|\n");
            for (Medicine m : matches.stream().limit(6).collect(Collectors.toList())) {
                String salt = (m.getComposition() != null && !m.getComposition().isBlank()) ? m.getComposition() : "Standard";
                String priceStr = "₹" + String.format("%.2f", m.getSellingPrice()) + " / " + m.getUnitType();
                String stock = m.getQuantity() > 0 ? "✅ In Stock" : "❌ Currently Out of Stock";
                sb.append(String.format("| **%s** (%s) | %s | %s | %s |\n", m.getName(), m.getManufacturer(), salt, priceStr, stock));
            }
        } else {
            sb.append("| Medicine | Salt / Composition | Stock | Shelf Rack | MRP | Schedule |\n");
            sb.append("|---|---|---|---|---|---|\n");
            for (Medicine m : matches.stream().limit(8).collect(Collectors.toList())) {
                String salt = (m.getComposition() != null && !m.getComposition().isBlank()) ? m.getComposition() : "N/A";
                sb.append(String.format("| **%s** | %s | %s | `%s` | ₹%.2f | %s |\n",
                        m.getName(), salt, m.getFormattedStock(), m.getRackLocation(), m.getSellingPrice(), m.getDrugSchedule()));
            }
        }
        return sb.toString();
    }

    private boolean matchesAny(String input, String... phrases) {
        for (String phrase : phrases) {
            if (input.contains(phrase)) return true;
        }
        return false;
    }

    private String sanitizePhone(String phone) {
        if (phone == null) return "";
        return phone.replaceAll("[^0-9+]", "");
    }

    private List<String> generateContextualSuggestions(String query, boolean customerMode) {
        if (customerMode) {
            return List.of("Store Timings & Hours", "Shop Contact Number", "Medicines for Acidity", "Order on WhatsApp");
        } else {
            return List.of("Low Stock Alerts", "Today's Sales & Profit", "Inventory Valuation", "Easy Operator Guide");
        }
    }

    private AiChatResponse buildResponse(String reply, String intent, List<String> suggestions, String disclaimer, String modelUsed) {
        return AiChatResponse.builder()
                .success(true)
                .reply(reply)
                .intent(intent)
                .suggestions(suggestions)
                .disclaimer(disclaimer)
                .modelUsed(modelUsed)
                .build();
    }
}
