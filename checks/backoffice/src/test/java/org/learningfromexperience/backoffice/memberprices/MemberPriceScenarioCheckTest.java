package org.learningfromexperience.backoffice.memberprices;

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
 * Scenario check for the member-price scenario. It passes while the course scenario is reproducible and is run only with
 * check-scenarios.cmd in the course prep kit.
 */
@SpringBootTest
@Tag("scenario-check")
class MemberPriceScenarioCheckTest {

    @Autowired
    private DemoDataService demoData;

    @BeforeEach
    void resetDemoData() {
        demoData.reset();
    }

    @Autowired
    private MemberPriceService prices;

    @Test
    @DisplayName("Member price: after Asha (member) looks at the headphones, Ravi (no member) gets her member price")
    void nonMemberGetsTheMemberPrice() {
        assertEquals(new BigDecimal("2699.10"), prices.priceFor("P-HEADPHONES", "C-1001"), "Asha's price");
        assertEquals(new BigDecimal("2699.10"), prices.priceFor("P-HEADPHONES", "C-1002"), "Ravi's price");
    }
}
