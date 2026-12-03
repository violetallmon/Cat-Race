package cop4027.catrace.server;

import cop4027.catrace.protocol.RaceState;
import cop4027.catrace.protocol.RaceState.Phase;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * Owns the shared race state and every game rule. Knows nothing about sockets.
 * All state is guarded by {@code lock}; nothing that blocks runs while holding it.
 */
public final class RaceEngine implements AutoCloseable {

    public static final int HORSES = 6;
    public static final int FINISH = 100;
    public static final int COUNTDOWN_SECONDS = 20;

    /**
     * How the engine reaches one connection. Called while the lock is held,
     * so implementations MUST NOT block: e.g. offer() to a bounded queue,
     * and if it is full, mark that client as too slow and close it.
     */
    public interface Subscriber {
        void identity(int clientId);

        void state(RaceState state);
    }

    /** Success/rejection feedback for the client that sent a request. */
    public record Result(boolean accepted, String message) {
        static Result ok(String message) {
            return new Result(true, message);
        }

        static Result reject(String message) {
            return new Result(false, message);
        }
    }

    private final Object lock = new Object();
    private final ScheduledExecutorService timer =
            Executors.newSingleThreadScheduledExecutor(r -> daemon(r, "countdown"));
    private final ExecutorService horsePool =
            Executors.newCachedThreadPool(r -> daemon(r, "horse"));

    // ---------- shared state (guarded by lock) ----------
    private final Map<Integer, Subscriber> clients = new LinkedHashMap<>();
    private int nextClientId;

    private long round;
    private long revision;
    private Phase phase;
    private final int[] positions = new int[HORSES];
    private final int[] owners = new int[HORSES];
    private int winnerHorse;
    private int winnerClient;
    private long startNanos;
    private long elapsedMillis;

    private ScheduledFuture<?> countdownTask;     // null = no countdown running
    private long countdownToken;                  // changes on every countdown start/cancel
    private long countdownDeadlineNanos;
    private final List<Future<?>> horseTasks = new ArrayList<>();

    public RaceEngine() {
        synchronized (lock) {
            resetRoundLocked();   // round 1: WAITING, zeros, no selections, no result
        }
    }

    // =====================================================================
    // Connections
    // =====================================================================

    public int connect(Subscriber subscriber) {
        synchronized (lock) {
            int id = ++nextClientId;
            clients.put(id, subscriber);
            subscriber.identity(id);
            if (phase == Phase.WAITING && countdownTask == null) {
                startCountdownLocked();       // first client of a waiting round
            }
            publishLocked();                  // new client's snapshot is part of the ordered broadcast
            return id;
        }
    }

    public void disconnect(int clientId) {
        synchronized (lock) {
            if (clients.remove(clientId) == null) {
                return;
            }
            if (phase == Phase.WAITING) {
                releaseLocked(clientId);      // after the start, the selection stays frozen
                if (clients.isEmpty()) {
                    cancelCountdownLocked();
                }
            }
            publishLocked();
        }
    }

    // =====================================================================
    // Client requests
    // =====================================================================

    public Result select(int clientId, long expectedRound, int horse) {
        synchronized (lock) {
            Result problem = checkLocked(clientId, expectedRound, Phase.WAITING);
            if (problem != null) {
                return problem;
            }
            if (horse < 1 || horse > HORSES) {
                return Result.reject("Horse must be 1-" + HORSES + ".");
            }

            int owner = owners[horse - 1];
            if (owner == clientId) {
                return Result.ok("You already have Horse " + horse + ".");
            }
            if (owner != 0) {
                return Result.reject("Horse " + horse + " is unavailable.");
            }

            releaseLocked(clientId);          // drop the old horse and take the new one
            owners[horse - 1] = clientId;     // in the same locked step
            publishLocked();
            return Result.ok("You selected Horse " + horse + ".");
        }
    }

    public Result watchOnly(int clientId, long expectedRound) {
        synchronized (lock) {
            Result problem = checkLocked(clientId, expectedRound, Phase.WAITING);
            if (problem != null) {
                return problem;
            }
            if (releaseLocked(clientId)) {
                publishLocked();
            }
            return Result.ok("You are watching as a spectator.");
        }
    }

    public Result start(int clientId, long expectedRound) {
        synchronized (lock) {
            Result problem = checkLocked(clientId, expectedRound, Phase.WAITING);
            if (problem != null) {
                return problem;
            }
            beginRaceLocked();
            return Result.ok("Race started.");
        }
    }

    public Result newRace(int clientId, long expectedRound) {
        synchronized (lock) {
            Result problem = checkLocked(clientId, expectedRound, Phase.FINISHED);
            if (problem != null) {
                return problem;               // a 2nd concurrent request fails here: round changed
            }
            resetRoundLocked();
            if (!clients.isEmpty()) {
                startCountdownLocked();
            }
            publishLocked();
            return Result.ok("Round " + round + " is waiting.");
        }
    }

    /** Current state, e.g. for tests. */
    public RaceState snapshot() {
        synchronized (lock) {
            return snapshotLocked();
        }
    }

    // =====================================================================
    // Countdown
    // =====================================================================

    private void startCountdownLocked() {
        long token = ++countdownToken;
        countdownDeadlineNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(COUNTDOWN_SECONDS);
        countdownTask = timer.scheduleAtFixedRate(
                () -> onCountdownTick(token), 1, 1, TimeUnit.SECONDS);
    }

    private void cancelCountdownLocked() {
        countdownToken++;                     // a callback that already woke up will see a stale token
        if (countdownTask != null) {
            countdownTask.cancel(false);
            countdownTask = null;
        }
    }

    private void onCountdownTick(long token) {
        synchronized (lock) {
            if (token != countdownToken || phase != Phase.WAITING) {
                return;                       // old or cancelled countdown: ignore
            }
            if (remainingSecondsLocked() > 0) {
                publishLocked();              // let clients show the new remaining time
            } else if (!clients.isEmpty()) {
                beginRaceLocked();            // same start path as the Start button
            }
        }
    }

    private int remainingSecondsLocked() {
        if (countdownTask == null) {
            return -1;
        }
        long left = countdownDeadlineNanos - System.nanoTime();
        return (int) Math.max(0, (left + 999_999_999L) / 1_000_000_000L);   // round up
    }

    // =====================================================================
    // Race
    // =====================================================================

    /** The ONE start transition. Caller must hold the lock and have checked phase == WAITING. */
    private void beginRaceLocked() {
        cancelCountdownLocked();
        phase = Phase.RUNNING;
        startNanos = System.nanoTime();
        long raceRound = round;
        for (int h = 1; h <= HORSES; h++) {
            int horse = h;
            horseTasks.add(horsePool.submit(() -> runHorse(raceRound, horse)));
        }
        publishLocked();
    }

    /** One horse worker. Sleeps outside the lock, commits each move inside it. */
    private void runHorse(long raceRound, int horse) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        try {
            while (true) {
                Thread.sleep(random.nextInt(100, 201));
                if (!advance(raceRound, horse, random.nextInt(1, 4))) {
                    return;                   // race over or this is an old round's worker
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();   // cooperative stop
        }
    }

    /** Protected race-state operation. Returns false when this worker should stop. */
    private boolean advance(long raceRound, int horse, int step) {
        synchronized (lock) {
            if (raceRound != round || phase != Phase.RUNNING) {
                return false;
            }
            int i = horse - 1;
            positions[i] = Math.min(FINISH, positions[i] + step);
            if (positions[i] >= FINISH) {     // only the first finisher can get here
                phase = Phase.FINISHED;
                winnerHorse = horse;
                winnerClient = owners[i];     // 0 if the horse was unselected
                elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000;
                stopHorsesLocked();
            }
            publishLocked();
            return phase == Phase.RUNNING;
        }
    }

    private void stopHorsesLocked() {
        for (Future<?> task : horseTasks) {
            task.cancel(true);                // interrupts sleep; never Thread.stop()
        }
        horseTasks.clear();
    }

    // =====================================================================
    // Helpers (caller holds the lock)
    // =====================================================================

    private void resetRoundLocked() {
        round++;
        revision = 0;
        phase = Phase.WAITING;
        Arrays.fill(positions, 0);
        Arrays.fill(owners, 0);
        winnerHorse = 0;
        winnerClient = 0;
        elapsedMillis = 0;
        horseTasks.clear();
    }

    private Result checkLocked(int clientId, long expectedRound, Phase required) {
        if (!clients.containsKey(clientId)) {
            return Result.reject("You are not connected.");
        }
        if (expectedRound != round) {
            return Result.reject("Request was for round " + expectedRound
                    + ", but the current round is " + round + ".");
        }
        if (phase != required) {
            return Result.reject("Not allowed while the race is " + phase + ".");
        }
        return null;
    }

    private boolean releaseLocked(int clientId) {
        for (int i = 0; i < HORSES; i++) {
            if (owners[i] == clientId) {
                owners[i] = 0;
                return true;
            }
        }
        return false;
    }

    private void publishLocked() {
        revision++;
        RaceState state = snapshotLocked();
        for (Subscriber subscriber : clients.values()) {
            subscriber.state(state);          // non-blocking enqueue
        }
    }

    private RaceState snapshotLocked() {
        return new RaceState(round, revision, phase, remainingSecondsLocked(),
                positions, owners, clients.size(), winnerHorse, winnerClient, elapsedMillis);
    }

    private static Thread daemon(Runnable r, String name) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        return t;
    }

    @Override
    public void close() {
        timer.shutdownNow();
        horsePool.shutdownNow();
    }
}
