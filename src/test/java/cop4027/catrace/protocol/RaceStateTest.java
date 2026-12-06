package cop4027.catrace.protocol;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class RaceStateTest {

    @Test
    void copiesArraysOnConstructionAndWhenAccessed() {
        int[] positions = {1, 2, 3, 4, 5, 6};
        int[] owners = {6, 5, 4, 3, 2, 1};
        RaceState state = new RaceState(
                3, 8, RaceState.Phase.RUNNING, 0, positions, owners, 2, 0, 0, 125);

        positions[0] = 99;
        owners[0] = 99;
        assertArrayEquals(new int[]{1, 2, 3, 4, 5, 6}, state.positions());
        assertArrayEquals(new int[]{6, 5, 4, 3, 2, 1}, state.owners());

        int[] returnedPositions = state.positions();
        int[] returnedOwners = state.owners();
        returnedPositions[1] = 99;
        returnedOwners[1] = 99;

        assertArrayEquals(new int[]{1, 2, 3, 4, 5, 6}, state.positions());
        assertArrayEquals(new int[]{6, 5, 4, 3, 2, 1}, state.owners());
        assertEquals(3, state.round());
        assertEquals(RaceState.Phase.RUNNING, state.phase());
        assertEquals(125, state.elapsedMillis());
    }
}
