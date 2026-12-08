package org.learningfromexperience.shopflow.loyalty;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.platform.testkit.engine.EngineTestKit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;

/**
 * Fix check for the loyalty-test (lesson 4) scenario: the complete correct behaviour. While the problem is there, at least one test
 * fails; after a complete fix, every test passes. Run by ValidateFix after a fix run, and by check-scenarios.cmd and check-solutions.cmd
 * in the course prep kit; never part of the application.
 */
@SpringBootTest
@Tag("fix-check")
class LoyaltyFixCheckTest {

    private static final String CLASS_ORDER = "org.junit.jupiter.api.ClassOrderer$ClassName";

    @Autowired
    private CampaignService campaignService;

    @BeforeEach
    void startFromNoCampaign() {
        campaignService.endCampaign();
    }

    @Test
    @DisplayName("Loyalty test fixed: all four loyalty tests pass together, in the order of the full run")
    void allLoyaltyTestsPassTogether() {
        EngineTestKit.engine("junit-jupiter")
                .configurationParameter("junit.jupiter.testclass.order.default", CLASS_ORDER)
                .selectors(selectClass(CampaignServiceTest.class), selectClass(LoyaltyPointsCalculatorTest.class))
                .execute()
                .testEvents()
                .assertStatistics(stats -> stats.succeeded(4).failed(0));
    }

    @Test
    @DisplayName("Loyalty test fixed: LoyaltyPointsCalculatorTest still passes on its own")
    void calculatorTestStillPassesAlone() {
        EngineTestKit.engine("junit-jupiter")
                .configurationParameter("junit.jupiter.testclass.order.default", CLASS_ORDER)
                .selectors(selectClass(LoyaltyPointsCalculatorTest.class))
                .execute()
                .testEvents()
                .assertStatistics(stats -> stats.succeeded(2).failed(0));
    }
}
