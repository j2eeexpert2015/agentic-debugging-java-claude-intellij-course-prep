package org.learningfromexperience.debugginglab.flashsale;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Scenario check for the flash sale. It passes while the course scenario is reproducible and is run only with
 * check-scenarios.cmd in the course prep kit.
 */
@Tag("scenario-check")
class FlashSaleScenarioCheckTest {

    @Test
    @DisplayName("Flash sale: both buyers are confirmed for the one unit, and the stock goes to -1")
    void bothBuyersGetTheLastUnit() throws Exception {
        FlashSaleCounter counter = new FlashSaleCounter(FlashSaleApplication.PRODUCT, FlashSaleApplication.PRICE, 1,
                new PaymentGateway());

        List<SaleResult> results = FlashSaleApplication.run(counter);

        assertEquals(2, results.stream().filter(SaleResult::confirmed).count(), "confirmed buyers");
        assertEquals(-1, counter.unitsLeft(), "units left");
    }
}
