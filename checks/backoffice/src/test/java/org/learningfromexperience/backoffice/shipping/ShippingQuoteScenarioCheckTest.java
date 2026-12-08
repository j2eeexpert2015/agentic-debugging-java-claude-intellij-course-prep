package org.learningfromexperience.backoffice.shipping;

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
 * Scenario check for the free-shipping-charged scenario. It passes while the course scenario is reproducible and is run only with
 * check-scenarios.cmd in the course prep kit.
 */
@SpringBootTest
@Tag("scenario-check")
class ShippingQuoteScenarioCheckTest {

    @Autowired
    private DemoDataService demoData;

    @BeforeEach
    void resetDemoData() {
        demoData.reset();
    }

    @Autowired
    private QuoteService quotes;

    @Test
    @DisplayName("Shipping: goods worth 600 with 20% off are charged 50 for delivery")
    void deliveryChargedOnGoodsWorthSixHundred() {
        Quote quote = quotes.quote(new QuoteRequest(new BigDecimal("300.00"), 2, 20));

        assertEquals(new BigDecimal("600.00"), quote.goods(), "goods");
        assertEquals(new BigDecimal("50.00"), quote.shipping(), "delivery charge");
    }
}
