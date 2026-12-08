package org.learningfromexperience.backoffice.productcodes;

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
 * Scenario check for the pick-request-rejected scenario. It passes while the course scenario is reproducible and is run only with
 * check-scenarios.cmd in the course prep kit.
 */
@SpringBootTest
@Tag("scenario-check")
class PickRequestScenarioCheckTest {

    @Autowired
    private DemoDataService demoData;

    @BeforeEach
    void resetDemoData() {
        demoData.reset();
    }

    @Autowired
    private FulfilmentService fulfilment;

    @Test
    @DisplayName("Pick request: the valid product code SKU-208 is rejected")
    void validCodeIsRejected() {
        IllegalArgumentException rejected = assertThrows(IllegalArgumentException.class,
                () -> fulfilment.accept("SKU-208", 1));
        assertTrue(rejected.getMessage().startsWith("Unknown product code"), rejected.getMessage());
    }
}
