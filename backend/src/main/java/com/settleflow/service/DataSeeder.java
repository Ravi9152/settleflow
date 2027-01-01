package com.settleflow.service;

import com.settleflow.domain.*;
import com.settleflow.dto.ApiDtos.CreateExpenseRequest;
import com.settleflow.dto.ApiDtos.SplitInputDto;
import com.settleflow.dto.ApiDtos.TopUpRequest;
import com.settleflow.repository.ExpenseGroupRepository;
import com.settleflow.repository.UserRepository;
import com.settleflow.repository.WalletAccountRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Seeds realistic Indian demo users, funded wallets, and tangled expense groups
 * so interviewers can immediately explore Min-Cash-Flow debt simplification,
 * Strategy splits, Observer notifications, and Wallet idempotency.
 */
@Component
@org.springframework.context.annotation.Profile("!test")
public class DataSeeder implements CommandLineRunner {
    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private final boolean seedEnabled;
    private final UserRepository userRepository;
    private final WalletAccountRepository walletRepository;
    private final ExpenseGroupRepository groupRepository;
    private final WalletService walletService;
    private final ExpenseService expenseService;
    private final PasswordEncoder passwordEncoder;

    public DataSeeder(
            @Value("${app.seed.enabled:true}") boolean seedEnabled,
            UserRepository userRepository,
            WalletAccountRepository walletRepository,
            ExpenseGroupRepository groupRepository,
            WalletService walletService,
            ExpenseService expenseService,
            PasswordEncoder passwordEncoder) {
        this.seedEnabled = seedEnabled;
        this.userRepository = userRepository;
        this.walletRepository = walletRepository;
        this.groupRepository = groupRepository;
        this.walletService = walletService;
        this.expenseService = expenseService;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        if (!seedEnabled || userRepository.count() > 0) {
            return;
        }
        log.info("Seeding SettleFlow demo workspace...");

        String pwHash = passwordEncoder.encode("password123");
        User aarav = createUser("Aarav Sharma", "aarav@settleflow.dev", pwHash, "AS");
        User priya = createUser("Priya Nair", "priya@settleflow.dev", pwHash, "PN");
        User rohan = createUser("Rohan Mehta", "rohan@settleflow.dev", pwHash, "RM");
        User meera = createUser("Meera Kulkarni", "meera@settleflow.dev", pwHash, "MK");

        // Fund wallets via WalletService so double-entry ledger entries exist from the start
        walletService.topUp(aarav.getId(), new TopUpRequest(2_500_000L, "Opening Balance (UPI)"), "seed-topup-aarav");
        walletService.topUp(priya.getId(), new TopUpRequest(1_850_000L, "Opening Balance (UPI)"), "seed-topup-priya");
        walletService.topUp(rohan.getId(), new TopUpRequest(1_400_000L, "Opening Balance (IMPS)"), "seed-topup-rohan");
        walletService.topUp(meera.getId(), new TopUpRequest(2_100_000L, "Opening Balance (UPI)"), "seed-topup-meera");

        // Group 1: Goa Weekend Trip — showcases EQUAL, EXACT, PERCENTAGE & rich graph simplification
        ExpenseGroup goa = new ExpenseGroup(
                UUID.randomUUID(),
                "Goa Weekend Trip",
                "Anjuna villa, scooters, dinners & beach club split",
                aarav,
                Set.of(aarav, priya, rohan, meera)
        );
        groupRepository.save(goa);

        // Expense 1 (EQUAL): Villa stay ₹12,000 paid by Aarav
        expenseService.createExpense(goa.getId(), aarav.getId(), new CreateExpenseRequest(
                aarav.getId(), "Anjuna Beach Villa (2 Nights)", 1_200_000L, SplitType.EQUAL,
                List.of(
                        new SplitInputDto(aarav.getId(), null, null),
                        new SplitInputDto(priya.getId(), null, null),
                        new SplitInputDto(rohan.getId(), null, null),
                        new SplitInputDto(meera.getId(), null, null)
                )
        ));

        // Expense 2 (EXACT): Beach Shack Dinner ₹4,200 paid by Priya
        expenseService.createExpense(goa.getId(), priya.getId(), new CreateExpenseRequest(
                priya.getId(), "Thalassa Sunset Dinner", 420_000L, SplitType.EXACT,
                List.of(
                        new SplitInputDto(aarav.getId(), 120_000L, null),
                        new SplitInputDto(priya.getId(), 90_000L, null),
                        new SplitInputDto(rohan.getId(), 110_000L, null),
                        new SplitInputDto(meera.getId(), 100_000L, null)
                )
        ));

        // Expense 3 (PERCENTAGE): Scooter Rentals + Fuel ₹3,000 paid by Rohan
        expenseService.createExpense(goa.getId(), rohan.getId(), new CreateExpenseRequest(
                rohan.getId(), "Scooter Rentals & Fuel", 300_000L, SplitType.PERCENTAGE,
                List.of(
                        new SplitInputDto(aarav.getId(), null, new BigDecimal("25.00")),
                        new SplitInputDto(priya.getId(), null, new BigDecimal("25.00")),
                        new SplitInputDto(rohan.getId(), null, new BigDecimal("30.00")),
                        new SplitInputDto(meera.getId(), null, new BigDecimal("20.00"))
                )
        ));

        // Expense 4 (EQUAL): Water Sports ₹4,800 paid by Meera
        expenseService.createExpense(goa.getId(), meera.getId(), new CreateExpenseRequest(
                meera.getId(), "Parasailing & Kayaking", 480_000L, SplitType.EQUAL,
                List.of(
                        new SplitInputDto(aarav.getId(), null, null),
                        new SplitInputDto(priya.getId(), null, null),
                        new SplitInputDto(rohan.getId(), null, null),
                        new SplitInputDto(meera.getId(), null, null)
                )
        ));

        // Expense 5 (EXACT): Airport Cabs ₹2,650 paid by Aarav (creates cross edges!)
        expenseService.createExpense(goa.getId(), aarav.getId(), new CreateExpenseRequest(
                aarav.getId(), "Mopa Airport Cabs", 265_000L, SplitType.EXACT,
                List.of(
                        new SplitInputDto(aarav.getId(), 65_000L, null),
                        new SplitInputDto(priya.getId(), 100_000L, null),
                        new SplitInputDto(rohan.getId(), 100_000L, null)
                )
        ));

        // Group 2: Indiranagar Flatmates
        ExpenseGroup flat = new ExpenseGroup(
                UUID.randomUUID(),
                "Indiranagar Flatmates",
                "Monthly rent, utilities, groceries & Wi-Fi",
                priya,
                Set.of(aarav, priya, rohan)
        );
        groupRepository.save(flat);

        expenseService.createExpense(flat.getId(), priya.getId(), new CreateExpenseRequest(
                priya.getId(), "Monthly Rent — 3BHK", 5_400_000L, SplitType.PERCENTAGE,
                List.of(
                        new SplitInputDto(aarav.getId(), null, new BigDecimal("35.00")),
                        new SplitInputDto(priya.getId(), null, new BigDecimal("35.00")),
                        new SplitInputDto(rohan.getId(), null, new BigDecimal("30.00"))
                )
        ));

        expenseService.createExpense(flat.getId(), rohan.getId(), new CreateExpenseRequest(
                rohan.getId(), "BESCOM Electricity & ACT Fibernet", 480_000L, SplitType.EQUAL,
                List.of(
                        new SplitInputDto(aarav.getId(), null, null),
                        new SplitInputDto(priya.getId(), null, null),
                        new SplitInputDto(rohan.getId(), null, null)
                )
        ));

        expenseService.createExpense(flat.getId(), aarav.getId(), new CreateExpenseRequest(
                aarav.getId(), "Swiggy Instamart Groceries", 210_000L, SplitType.EQUAL,
                List.of(
                        new SplitInputDto(aarav.getId(), null, null),
                        new SplitInputDto(priya.getId(), null, null),
                        new SplitInputDto(rohan.getId(), null, null)
                )
        ));

        log.info("Demo seeding complete: 4 users, 2 groups, 8 expenses.");
    }

    private User createUser(String name, String email, String pwHash, String initials) {
        User u = new User(UUID.randomUUID(), name, email, pwHash, initials);
        userRepository.save(u);
        walletRepository.save(new WalletAccount(UUID.randomUUID(), u, 0L));
        return u;
    }
}
