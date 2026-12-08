package org.learningfromexperience.backoffice.membership;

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
 * Scenario check for the membership-tier scenario. It passes while the course scenario is reproducible and is run only with
 * check-scenarios.cmd in the course prep kit.
 */
@SpringBootTest
@Tag("scenario-check")
class MembershipTierScenarioCheckTest {

    @Autowired
    private DemoDataService demoData;

    @BeforeEach
    void resetDemoData() {
        demoData.reset();
    }

    @Autowired
    private MembershipController membership;

    @Test
    @DisplayName("Membership: M-1001 with 1,000 points is SILVER instead of GOLD")
    void thousandPointsIsSilver() {
        MembershipController.MemberTier tier = membership.tier("M-1001");

        assertEquals(1000, tier.points(), "points");
        assertEquals("SILVER", tier.tier(), "tier");
    }
}
