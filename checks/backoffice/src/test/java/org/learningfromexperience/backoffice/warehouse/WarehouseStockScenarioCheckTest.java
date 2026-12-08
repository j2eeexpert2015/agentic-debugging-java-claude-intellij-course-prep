package org.learningfromexperience.backoffice.warehouse;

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
 * Scenario check for the warehouse-out-of-stock scenario. It passes while the course scenario is reproducible and is run only with
 * check-scenarios.cmd in the course prep kit.
 */
@SpringBootTest
@Tag("scenario-check")
class WarehouseStockScenarioCheckTest {

    @Autowired
    private DemoDataService demoData;

    @BeforeEach
    void resetDemoData() {
        demoData.reset();
    }

    @Autowired
    private StockOrderService stockOrders;

    @Test
    @DisplayName("Warehouse: 5 units of SKU-311 are out of stock although the warehouse holds 1,200; SKU-310 works")
    void skuThreeElevenIsOutOfStock() {
        assertEquals("RESERVED", stockOrders.reserve("SKU-310", 5).status(), "SKU-310");
        assertThrows(org.learningfromexperience.backoffice.web.ConflictException.class,
                () -> stockOrders.reserve("SKU-311", 5), "SKU-311");
    }
}
