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
 * Scenario check for the delivery-note-not-saved scenario. It passes while the course scenario is reproducible and is run only with
 * check-scenarios.cmd in the course prep kit.
 */
@SpringBootTest
@Tag("scenario-check")
class DeliveryNoteScenarioCheckTest {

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
    @DisplayName("Delivery note: the save answers with the new note, but the order keeps the old one")
    void deliveryNoteIsNotKept() {
        OrderView answer = orders.updateDeliveryNote("ORD-1001", "Ring the bell on arrival");

        assertEquals("Ring the bell on arrival", answer.deliveryNote(), "note in the answer");
        assertEquals("Leave with the security desk", orders.get("ORD-1001").deliveryNote(), "note kept");
    }
}
