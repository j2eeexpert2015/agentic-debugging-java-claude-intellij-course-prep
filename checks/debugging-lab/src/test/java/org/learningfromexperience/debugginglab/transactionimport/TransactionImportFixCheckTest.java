package org.learningfromexperience.debugginglab.transactionimport;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Fix check for the transaction-import (lesson 6) scenario: the complete correct behaviour. While the problem is there, at least one test
 * fails; after a complete fix, every test passes. Run by ValidateFix after a fix run, and by check-scenarios.cmd and
 * check-solutions.cmd in the course prep kit; never part of the application.
 */
@Tag("fix-check")
class TransactionImportFixCheckTest {

    @Test
    @DisplayName("Transaction import fixed: 200 read, 199 imported, 1 rejected, so every transaction is accounted for")
    void everyTransactionIsImportedOrRejected() {
        ImportSummary summary = new TransactionImporter().importFile(TransactionImportApplication.TRANSACTION_FILE);

        assertEquals(200, summary.read(), "read");
        assertEquals(199, summary.imported(), "imported");
        assertEquals(1, summary.rejected(), "rejected");
        assertEquals(summary.read(), summary.imported() + summary.rejected(), "imported plus rejected");
    }
}
