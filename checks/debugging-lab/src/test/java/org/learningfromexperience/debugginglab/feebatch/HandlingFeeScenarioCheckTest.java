package org.learningfromexperience.debugginglab.feebatch;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Scenario check for the handling fee batch. It passes while the course scenario is reproducible and is run only
 * with check-scenarios.cmd in the course prep kit.
 */
@Tag("scenario-check")
class HandlingFeeScenarioCheckTest {

    @Test
    @DisplayName("Handling fee batch: every order shows 3,559 rupees instead of its own amount plus 49")
    void everyOrderShowsTheSameAmount() {
        List<Order> orders = HandlingFeeBatchApplication.run();

        assertEquals(40, orders.size(), "orders processed");
        assertEquals(new BigDecimal("3559.00"), orders.get(0).amount().value(), "first order (1,299 in the file)");
        assertEquals(1, orders.stream().map(o -> o.amount().value()).distinct().count(), "different amounts");
    }
}
