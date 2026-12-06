package cop4027.catrace.server;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cop4027.catrace.protocol.RaceState;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;

class RaceEngineTest {

    @Test
    void startsInWaitingStateAndPublishesClientIdentityAndSnapshot() {
        try (RaceEngine engine = new RaceEngine()) {
            RecordingSubscriber subscriber = new RecordingSubscriber();

            int clientId = engine.connect(subscriber);
            RaceState state = engine.snapshot();

            assertEquals(clientId, subscriber.clientId);
            assertEquals(RaceState.Phase.WAITING, state.phase());
            assertEquals(1, state.round());
            assertEquals(1, state.clientsConnected());
            assertEquals(1, state.revision());
            assertTrue(subscriber.states.size() >= 1);
            assertTrue(state.countdownSeconds() > 0);
            assertTrue(state.countdownSeconds() <= RaceEngine.COUNTDOWN_SECONDS);
        }
    }

    @Test
    void selectionCanBeChangedAndIsReleasedWhenWatching() {
        try (RaceEngine engine = new RaceEngine()) {
            RecordingSubscriber first = new RecordingSubscriber();
            RecordingSubscriber second = new RecordingSubscriber();
            int firstId = engine.connect(first);
            int secondId = engine.connect(second);
            long round = engine.snapshot().round();

            assertTrue(engine.select(firstId, round, 1).accepted());
            assertTrue(engine.select(firstId, round, 2).accepted());
            assertFalse(engine.select(secondId, round, 2).accepted());
            assertArrayEquals(new int[]{0, firstId, 0, 0, 0, 0},
                    engine.snapshot().owners());

            assertTrue(engine.watchOnly(firstId, round).accepted());
            assertArrayEquals(new int[RaceEngine.HORSES], engine.snapshot().owners());
            assertEquals("You are watching as a spectator.",
                    engine.watchOnly(firstId, round).message());
        }
    }

    @Test
    void rejectsInvalidAndStaleRequestsAndStartsOnlyOnce() {
        try (RaceEngine engine = new RaceEngine()) {
            int clientId = engine.connect(new RecordingSubscriber());
            long round = engine.snapshot().round();

            assertFalse(engine.select(clientId, round, 0).accepted());
            assertFalse(engine.select(clientId, round, RaceEngine.HORSES + 1).accepted());
            assertFalse(engine.select(clientId, round - 1, 1).accepted());
            assertTrue(engine.start(clientId, round).accepted());
            assertEquals(RaceState.Phase.RUNNING, engine.snapshot().phase());
            assertFalse(engine.start(clientId, round).accepted());
            assertFalse(engine.select(clientId, round, 1).accepted());
        }
    }

    @Test
    void disconnectReleasesSelectionAndRemovesClient() {
        try (RaceEngine engine = new RaceEngine()) {
            int clientId = engine.connect(new RecordingSubscriber());
            long round = engine.snapshot().round();
            assertTrue(engine.select(clientId, round, 3).accepted());

            engine.disconnect(clientId);

            assertEquals(0, engine.snapshot().clientsConnected());
            assertArrayEquals(new int[RaceEngine.HORSES], engine.snapshot().owners());
        }
    }

    private static final class RecordingSubscriber implements RaceEngine.Subscriber {
        private final List<RaceState> states = new CopyOnWriteArrayList<>();
        private volatile int clientId;

        @Override
        public void identity(int id) {
            clientId = id;
        }

        @Override
        public void state(RaceState state) {
            states.add(state);
        }
    }
}
