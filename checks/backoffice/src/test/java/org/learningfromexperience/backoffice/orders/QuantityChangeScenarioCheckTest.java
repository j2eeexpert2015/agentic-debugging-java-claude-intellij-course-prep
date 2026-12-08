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
 * Scenario check for the stock-after-quantity-change scenario. It passes while the course scenario is reproducible and is run only with
 * check-scenarios.cmd in the course prep kit.
 */
@SpringBootTest
@Tag("scenario-check")
class QuantityChangeScenarioCheckTest {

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
    @DisplayName("Quantity: changing ORD-1002 from 2 to 3 takes 3 units out of stock instead of 1")
    void quantityChangeTakesTooMuchStock() {
        orders.changeQuantity("ORD-1002", 3);

        assertEquals(7, stock.available("SKU-208"), "SKU-208 available after the change");
    }
}
