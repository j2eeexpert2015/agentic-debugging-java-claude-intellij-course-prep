package org.learningfromexperience.debugginglab.promotions;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.platform.testkit.engine.EngineTestKit;

import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;

/**
 * Scenario check for the price tests. It passes while the course scenario is reproducible and is run only with
 * check-scenarios.cmd in the course prep kit.
 */
@Tag("scenario-check")
class PriceTestsScenarioCheckTest {

    private static final String CLASS_ORDER = "org.junit.jupiter.api.ClassOrderer$ClassName";

    @BeforeEach
    void startWithoutPromotions() {
        PromotionRegistry.deactivate("DIWALI20");
        PromotionRegistry.deactivate("WEEKEND10");
    }

    @Test
    @DisplayName("Price tests: PriceCalculatorTest passes when it runs alone")
    void priceCalculatorTestPassesAlone() {
        EngineTestKit.engine("junit-jupiter")
                .configurationParameter("junit.jupiter.testclass.order.default", CLASS_ORDER)
                .selectors(selectClass(PriceCalculatorTest.class))
                .execute()
                .testEvents()
                .assertStatistics(stats -> stats.succeeded(2).failed(0));
    }

    @Test
    @DisplayName("Price tests: PriceCalculatorTest fails when it runs after FestivePromotionTest")
    void priceCalculatorTestFailsInTheFullRun() {
        EngineTestKit.engine("junit-jupiter")
                .configurationParameter("junit.jupiter.testclass.order.default", CLASS_ORDER)
                .selectors(selectClass(FestivePromotionTest.class), selectClass(PriceCalculatorTest.class))
                .execute()
                .testEvents()
                .assertStatistics(stats -> stats.succeeded(2).failed(2));
    }
}
