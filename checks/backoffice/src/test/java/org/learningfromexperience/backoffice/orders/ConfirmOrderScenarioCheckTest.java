package org.learningfromexperience.backoffice.orders;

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
 * Scenario check for the order-confirmation-fails scenario. It passes while the course scenario is reproducible and is run only with
 * check-scenarios.cmd in the course prep kit.
 */
@SpringBootTest
@Tag("scenario-check")
class ConfirmOrderScenarioCheckTest {

    @Autowired
    private DemoDataService demoData;

    @BeforeEach
    void resetDemoData() {
        demoData.reset();
    }

    @Autowired
    private OrderAdminService orders;

    @Autowired
    private StockService stock;

    @Test
    @DisplayName("Confirm: confirming ORD-1003 fails, and the order stays unconfirmed")
    void confirmationFails() {
        assertThrows(org.springframework.transaction.UnexpectedRollbackException.class, () -> orders.confirm("ORD-1003"));

        assertFalse(orders.get("ORD-1003").confirmed(), "ORD-1003 confirmed");
    }
}
