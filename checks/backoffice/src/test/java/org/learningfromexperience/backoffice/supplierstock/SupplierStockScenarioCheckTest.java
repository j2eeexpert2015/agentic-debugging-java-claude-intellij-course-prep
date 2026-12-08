package org.learningfromexperience.backoffice.supplierstock;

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
 * Scenario check for the supplier-stock scenario. It passes while the course scenario is reproducible and is run only with
 * check-scenarios.cmd in the course prep kit.
 */
@SpringBootTest
@Tag("scenario-check")
class SupplierStockScenarioCheckTest {

    @Autowired
    private DemoDataService demoData;

    @BeforeEach
    void resetDemoData() {
        demoData.reset();
    }

    @Autowired
    private SupplierStockService supplierStock;

    @Test
    @DisplayName("Supplier stock: the supplier reports 1,200 watches, the back office reads 1 and refuses 5")
    void twelveHundredIsReadAsOne() {
        SupplierStockService.SupplierAvailability result = supplierStock.check("P-WATCH", 5);

        assertEquals("1,200", result.reported(), "what the supplier reported");
        assertEquals(1, result.available(), "available as read");
        assertFalse(result.canDeliver(), "can deliver 5");
    }
}
