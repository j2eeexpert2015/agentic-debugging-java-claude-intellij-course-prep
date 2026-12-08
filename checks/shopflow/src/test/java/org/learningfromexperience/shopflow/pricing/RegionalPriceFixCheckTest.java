package org.learningfromexperience.shopflow.pricing;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.learningfromexperience.shopflow.catalog.CatalogController;
import org.learningfromexperience.shopflow.catalog.CatalogController.ProductView;
import org.learningfromexperience.shopflow.demo.DemoDataService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Fix check for the regional-price (lesson 1) scenario: the complete correct behaviour. While the problem is there, at least one test
 * fails; after a complete fix, every test passes. Run by ValidateFix after a fix run, and by check-scenarios.cmd and check-solutions.cmd
 * in the course prep kit; never part of the application.
 */
@SpringBootTest
@Tag("fix-check")
class RegionalPriceFixCheckTest {

    @Autowired
    private CatalogController catalogController;

    @Autowired
    private DemoDataService demoDataService;

    @BeforeEach
    void resetShop() {
        demoDataService.reset();
    }

    @Test
    @DisplayName("Regional price fixed: East first, then West, then East again: each region keeps its own price")
    void eastThenWest() {
        assertEquals(new BigDecimal("2999.00"), headphonesPriceIn("EAST"), "East");
        assertEquals(new BigDecimal("3149.00"), headphonesPriceIn("WEST"), "West after East");
        assertEquals(new BigDecimal("2999.00"), headphonesPriceIn("EAST"), "East again");
    }

    @Test
    @DisplayName("Regional price fixed: West first, then East: each region keeps its own price")
    void westThenEast() {
        assertEquals(new BigDecimal("3149.00"), headphonesPriceIn("WEST"), "West");
        assertEquals(new BigDecimal("2999.00"), headphonesPriceIn("EAST"), "East after West");
    }

    private BigDecimal headphonesPriceIn(String region) {
        return catalogController.products(region).stream()
                .filter(p -> p.id().equals("P-HEADPHONES"))
                .map(ProductView::price)
                .findFirst()
                .orElseThrow();
    }
}
