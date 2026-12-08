package org.learningfromexperience.debugginglab.discountbatch;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Fix check for the discount-batch (lesson 5) scenario: the complete correct behaviour. While the problem is there, at least one test
 * fails; after a complete fix, every test passes. Run by ValidateFix after a fix run, and by check-scenarios.cmd and
 * check-solutions.cmd in the course prep kit; never part of the application.
 */
@Tag("fix-check")
class DiscountBatchFixCheckTest {

    @Test
    @DisplayName("Discount batch fixed: CUST-0427 (Gold, 7 years) gets 17%")
    void custFourTwoSevenGetsSeventeenPercent() {
        assertEquals(17, percentOf(DiscountBatchApplication.run(), "CUST-0427"), "discount of CUST-0427");
    }

    @Test
    @DisplayName("Discount batch fixed: every one of the 1,000 customers gets the discount of their tier and years")
    void everyCustomerGetsTheRightDiscount() {
        List<DiscountResult> results = DiscountBatchApplication.run();
        assertEquals(1000, results.size(), "customers processed");
        List<String> wrong = results.stream()
                .filter(r -> r.percent() != expectedPercent(r.customer()))
                .map(r -> r.customer().customerId() + " got " + r.percent() + "%, expected " + expectedPercent(r.customer()) + "%")
                .toList();
        assertTrue(wrong.isEmpty(), "customers with a wrong discount: " + wrong);
    }

    /** The published rules: Gold 15%, Silver 10%, Bronze 5%, otherwise 0%; plus 2% from 5 years. */
    private static int expectedPercent(Customer customer) {
        String tier = customer.tier() == null ? ""
                : customer.tier().replaceAll("[\\s\\u00A0\\u2007\\u202F\\u200B\\uFEFF]+", "").toUpperCase(Locale.ROOT);
        int base = switch (tier) {
            case "GOLD" -> 15;
            case "SILVER" -> 10;
            case "BRONZE" -> 5;
            default -> 0;
        };
        return base + (customer.yearsActive() >= 5 ? 2 : 0);
    }

    private static int percentOf(List<DiscountResult> results, String customerId) {
        return results.stream().filter(r -> r.customer().customerId().equals(customerId)).findFirst().orElseThrow().percent();
    }
}
