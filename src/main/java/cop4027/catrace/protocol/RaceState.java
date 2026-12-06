package cop4027.catrace.protocol;

/**
 * Immutable snapshot of one round, shared by the server and the client.
 * Arrays are indexed 0-5 for cats 1-6.
 */
public record RaceState(
        long round,
        long revision,
        Phase phase,
        int countdownSeconds,   // -1 when no countdown is running
        int[] positions,
        int[] owners,           // owning client id per cat, 0 = available
        int clientsConnected,
        int winnerCat,          // 0 = no winner yet
        int winnerClient,       // 0 = nobody won (or no result yet)
        long elapsedMillis) {

    public enum Phase { WAITING, RUNNING, FINISHED }

    public RaceState {                       // defensive copies keep the snapshot immutable
        positions = positions.clone();
        owners = owners.clone();
    }

    @Override
    public int[] positions() {
        return positions.clone();
    }

    @Override
    public int[] owners() {
        return owners.clone();
    }
}
