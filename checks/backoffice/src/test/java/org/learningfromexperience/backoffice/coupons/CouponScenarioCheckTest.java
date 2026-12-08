package org.learningfromexperience.backoffice.coupons;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.learningfromexperience.backoffice.demo.DemoDataService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Scenario check for the coupon-rejected scenario. It passes while the course scenario is reproducible and is run only with
 * check-scenarios.cmd in the course prep kit.
 */
@SpringBootTest
@Tag("scenario-check")
class CouponScenarioCheckTest {

    @Autowired
    private DemoDataService demoData;

    @BeforeEach
    void resetDemoData() {
        demoData.reset();
    }

    @Autowired
    private CouponService coupons;

    @Test
    @DisplayName("Coupon: WELCOME100 is refused for a cart of exactly 500.00, accepted for 500.01")
    void exactMinimumIsRefused() {
        assertFalse(coupons.check("WELCOME100", new BigDecimal("500.00")).accepted(), "500.00 accepted");
        assertTrue(coupons.check("WELCOME100", new BigDecimal("500.01")).accepted(), "500.01 accepted");
    }
}
