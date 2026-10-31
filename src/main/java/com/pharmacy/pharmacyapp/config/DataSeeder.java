package com.pharmacy.pharmacyapp.config;

import com.pharmacy.pharmacyapp.model.AdminUser;
import com.pharmacy.pharmacyapp.model.Medicine;
import com.pharmacy.pharmacyapp.repository.AdminUserRepository;
import com.pharmacy.pharmacyapp.repository.MedicineRepository;
import com.pharmacy.pharmacyapp.service.ShopSettingsService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

@Component
public class DataSeeder implements CommandLineRunner {

    private final AdminUserRepository adminUserRepository;
    private final MedicineRepository medicineRepository;
    private final ShopSettingsService shopSettingsService;
    private final PasswordEncoder passwordEncoder;

    public DataSeeder(AdminUserRepository adminUserRepository,
                      MedicineRepository medicineRepository,
                      ShopSettingsService shopSettingsService,
                      PasswordEncoder passwordEncoder) {
        this.adminUserRepository = adminUserRepository;
        this.medicineRepository = medicineRepository;
        this.shopSettingsService = shopSettingsService;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        // 1. Ensure default owner/admin account exists with ROLE_ADMIN
        Optional<AdminUser> existingAdmin = adminUserRepository.findByUsername("admin");
        if (existingAdmin.isPresent()) {
            AdminUser admin = existingAdmin.get();
            if (admin.getRole() == null || !"ROLE_ADMIN".equals(admin.getRole())) {
                admin.setRole("ROLE_ADMIN");
                if (admin.getFullName() == null) {
                    admin.setFullName("Pharmacy Owner");
                }
                adminUserRepository.save(admin);
            }
        } else {
            AdminUser admin = new AdminUser();
            admin.setUsername("admin");
            admin.setFullName("Pharmacy Owner");
            admin.setRole("ROLE_ADMIN");
            admin.setPassword(passwordEncoder.encode("admin123"));
            adminUserRepository.save(admin);
            System.out.println(">>> Default owner admin created - username: admin / password: admin123");
        }

        // 2. Ensure Shop Settings are initialized
        try {
            shopSettingsService.getSettings();
        } catch (Exception e) {
            System.err.println("Shop settings initialization notice: " + e.getMessage());
        }

        // 3. Populate initial pharmacy inventory if database is fresh
        if (medicineRepository.count() == 0) {
            seedInitialMedicines();
        }
    }

    private void seedInitialMedicines() {
        Medicine m1 = createMedicine("Dolo 650", "Analgesic / Antipyretic", "Paracetamol 650mg", "Micro Labs", "Rack A-1", "Strip", 15, 22.0, 31.50, 120, "BAT-8812", "2027-10", "OTC");
        Medicine m2 = createMedicine("Calpol 650", "Analgesic / Antipyretic", "Paracetamol 650mg", "GSK Pharma", "Rack A-1", "Strip", 15, 23.5, 33.00, 85, "BAT-8921", "2027-12", "OTC");
        Medicine m3 = createMedicine("Pan 40", "Gastrointestinal", "Pantoprazole 40mg", "Alkem Laboratories", "Rack B-2", "Strip", 15, 95.0, 155.00, 60, "BAT-7734", "2027-08", "Schedule H");
        Medicine m4 = createMedicine("Digene Gel (Mint 200ml)", "Antacid", "Magnesium Hydroxide + Simethicone", "Abbott", "Counter Shelf 1", "Bottle", 1, 110.0, 154.00, 25, "BAT-4450", "2027-05", "OTC");
        Medicine m5 = createMedicine("Cetirizine 10mg (Cetzine)", "Antihistamine / Allergy", "Cetirizine Hydrochloride 10mg", "Dr. Reddy's", "Rack C-3", "Strip", 10, 14.0, 22.00, 110, "BAT-6619", "2028-02", "OTC");
        Medicine m6 = createMedicine("Azithral 500", "Antibiotics", "Azithromycin 500mg", "Alembic Pharma", "Rack D-1", "Strip", 5, 82.0, 129.50, 45, "BAT-3321", "2027-04", "Schedule H");
        Medicine m7 = createMedicine("Electral ORS (Powder 21.8g)", "Rehydration Salts", "Oral Rehydration Salt WHO Formula", "FDC Ltd", "Counter Shelf 2", "Piece", 1, 16.0, 22.50, 200, "BAT-1102", "2028-06", "OTC");
        Medicine m8 = createMedicine("Betadine 5% Ointment (20g)", "Antiseptic & Wound Care", "Povidone Iodine 5% w/w", "Win-Medicare", "First Aid Shelf", "Piece", 1, 62.0, 85.00, 35, "BAT-9932", "2027-09", "OTC");
        Medicine m9 = createMedicine("Ascoril D Plus Syrup (100ml)", "Cough & Cold", "Dextromethorphan + Phenylephrine", "Glenmark", "Rack B-4", "Bottle", 1, 98.0, 138.00, 4, "BAT-5541", "2027-03", "Schedule H");
        Medicine m10 = createMedicine("Volini Pain Relief Gel (30g)", "Pain Relief Topical", "Diclofenac Diethylamine + Linseed Oil", "Sun Pharma", "Counter Shelf 1", "Piece", 1, 95.0, 140.00, 3, "BAT-2287", "2027-11", "OTC");

        medicineRepository.saveAll(List.of(m1, m2, m3, m4, m5, m6, m7, m8, m9, m10));
        System.out.println(">>> Initialized starter pharmacy inventory with 10 essential medicines and rack locations.");
    }

    private Medicine createMedicine(String name, String category, String composition, String manufacturer,
                                   String rackLocation, String unitType, int packSize, double buyingPrice,
                                   double sellingPrice, int quantity, String batch, String expiry, String schedule) {
        Medicine m = new Medicine();
        m.setName(name);
        m.setCategory(category);
        m.setComposition(composition);
        m.setManufacturer(manufacturer);
        m.setRackLocation(rackLocation);
        m.setUnitType(unitType);
        m.setPackSize(packSize);
        m.setBuyingPrice(buyingPrice);
        m.setSellingPrice(sellingPrice);
        m.setQuantity(quantity);
        m.setBatchNumber(batch);
        m.setExpiryDate(expiry);
        m.setDrugSchedule(schedule);
        m.setLowStockThreshold(5);
        m.setGstRate(12.0);
        return m;
    }
}
