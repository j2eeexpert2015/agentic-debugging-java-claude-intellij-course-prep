package org.learningfromexperience.debugginglab.loyaltypoints;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Scenario check for the loyalty points batch. It passes while the course scenario is reproducible and is run only
 * with check-scenarios.cmd in the course prep kit.
 */
@Tag("scenario-check")
class LoyaltyPointsScenarioCheckTest {

    @Test
    @DisplayName("Loyalty points batch: member 127 earns 47 points, member 128 earns nothing for 4,530 rupees")
    void memberFrom128OnEarnsNoPoints() {
        List<PointsStatement> statements = PointsBatchApplication.run();

        assertEquals(300, statements.size(), "members processed");
        assertEquals(47, statementOf(statements, 127L).pointsEarned(), "points of member 127");
        assertEquals(0, statementOf(statements, 128L).purchases(), "purchases found for member 128");
        assertEquals(0, statementOf(statements, 128L).pointsEarned(), "points of member 128");
    }

    private static PointsStatement statementOf(List<PointsStatement> statements, Long customerId) {
        return statements.stream().filter(s -> s.account().customerId().equals(customerId)).findFirst().orElseThrow();
    }
}
