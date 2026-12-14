package io.github.warfolame.moveorder.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class CrewTest {

    private final Crew medeu = new Crew(CrewId.newId(), "Medeu", 2, "Ford Transit, 3 m", true);

    @Test
    void twoMoversTakeUpToFourRooms() {
        assertEquals(4, medeu.maxRooms());
        medeu.checkCanTake(4);
    }

    @Test
    void aBiggerMoveNeedsABiggerCrew() {
        CrewUnavailable e = assertThrows(CrewUnavailable.class, () -> medeu.checkCanTake(5));
        assertEquals("crew Medeu (2 movers) takes at most 4 rooms, the move has 5", e.getMessage());
    }

    @Test
    void anInactiveCrewTakesNothing() {
        assertThrows(CrewUnavailable.class, () -> medeu.withActive(false).checkCanTake(1));
    }

    @Test
    void sizeIsTwoToEight() {
        assertThrows(IllegalArgumentException.class, () -> new Crew(CrewId.newId(), "Solo", 1, "Bike", true));
        assertThrows(IllegalArgumentException.class, () -> new Crew(CrewId.newId(), "Army", 9, "Train", true));
    }
}
