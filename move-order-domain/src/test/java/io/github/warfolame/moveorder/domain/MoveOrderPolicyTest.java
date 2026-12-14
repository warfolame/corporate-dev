package io.github.warfolame.moveorder.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MoveOrderPolicyTest {

    private final MoveOrderPolicy policy = new MoveOrderPolicy();

    /** The same four rows as the "Status table" in README.md: two allowed, two forbidden. */
    @ParameterizedTest(name = "{0} -> {1}: allowed={2} ({3})")
    @CsvSource(delimiter = '|', textBlock = """
            REQUESTED | SCHEDULED   | yes | crew and date assigned
            SCHEDULED | IN_PROGRESS | yes | crew arrived, move started
            REQUESTED | COMPLETED   | no  | cannot close an order with no crew scheduled (skipped scheduling)
            COMPLETED | IN_PROGRESS | no  | cannot reopen a completed, paid order
            """)
    void moveFollowsStatusTable(MoveOrderStatus from, MoveOrderStatus to, String allowed, String reason) {
        check(from, to, allowed, reason);
    }

    /** The rest of the lifecycle, as in README.md "Midterm 2: Lifecycle": complete and cancel. */
    @ParameterizedTest(name = "{0} -> {1}: allowed={2} ({3})")
    @CsvSource(delimiter = '|', textBlock = """
            IN_PROGRESS | COMPLETED | yes | the money is settled, the move is closed
            REQUESTED   | CANCELLED | yes | the customer called it off before a crew was booked
            SCHEDULED   | CANCELLED | yes | called off after booking: the crew's day is freed
            IN_PROGRESS | CANCELLED | no  | the crew is already carrying the boxes
            CANCELLED   | SCHEDULED | no  | a cancelled order stays cancelled: take a new order
            COMPLETED   | CANCELLED | no  | a settled order is never cancelled
            """)
    void moveFollowsTheFullLifecycle(MoveOrderStatus from, MoveOrderStatus to, String allowed, String reason) {
        check(from, to, allowed, reason);
    }

    private void check(MoveOrderStatus from, MoveOrderStatus to, String allowed, String reason) {
        switch (allowed) {
            case "yes" -> assertEquals(to, policy.move(from, to), reason);
            case "no" -> assertThrows(IllegalStateException.class, () -> policy.move(from, to), reason);
            default -> fail("Allowed must be 'yes' or 'no', but was: " + allowed);
        }
    }
}
