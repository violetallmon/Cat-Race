
package cop4027.catrace.server;

import cop4027.catrace.protocol.Protocol;
import cop4027.catrace.protocol.RaceState;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class RaceServer implements AutoCloseable {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int DEFAULT_PORT = 55000;

    private final RaceEngine engine = new RaceEngine();
    private final ServerSocket listener;
    private final ExecutorService handlers = Executors.newCachedThreadPool();
    private final Set<ClientSession> sessions = ConcurrentHashMap.newKeySet();

    public RaceServer(int port) throws IOException {
        listener = new ServerSocket(port);
    }

    public void serve() throws IOException {
        while (!listener.isClosed()) {
            try {
                Socket socket = listener.accept();
                handlers.execute(() -> handleClient(socket));
            } catch (SocketException e) {
                if (listener.isClosed()) {
                    return;
                }
                throw e;
            }
        }
    }

    private void handleClient(Socket socket) {
        ClientSession session = null;

        try {
            session = new ClientSession(socket);
            sessions.add(session);

            session.startWriter();
            engine.connect(session);
            session.readRequests();

        } catch (IOException e) {
            System.err.println("Connection ended: " + e.getMessage());
        } finally {
            if (session != null) {
                session.close();
            } else {
                try {
                    socket.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private final class ClientSession implements RaceEngine.Subscriber, AutoCloseable {

        private final Socket socket;
        private final BufferedReader input;
        private final BufferedWriter output;
        private final BlockingQueue<Object> outgoing =
                new ArrayBlockingQueue<>(256);
        private final AtomicBoolean closed = new AtomicBoolean(false);

        private volatile int clientId;
        private Thread writerThread;

        ClientSession(Socket socket) throws IOException {
            this.socket = socket;

            input = new BufferedReader(new InputStreamReader(
                    socket.getInputStream(), StandardCharsets.UTF_8));

            output = new BufferedWriter(new OutputStreamWriter(
                    socket.getOutputStream(), StandardCharsets.UTF_8));
        }

        void startWriter() {
            writerThread = new Thread(() -> {
                try {
                    while (!closed.get()) {
                        Object message = outgoing.take();

                        output.write(JSON.writeValueAsString(message));
                        output.newLine();
                        output.flush();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (IOException e) {
                    close();
                }
            }, "race-client-sender");

            writerThread.setDaemon(true);
            writerThread.start();
        }

        private void enqueue(Object message) {
            if (closed.get()) {
                return;
            }

            if (!outgoing.offer(message)) {
                // Disconnect slow clients outside the game-state lock.
                handlers.execute(this::close);
            }
        }

        @Override
        public void identity(int id) {
            clientId = id;
            enqueue(Map.of(
                    "type", "identity",
                    "clientId", id
            ));
        }

        @Override
        public void state(RaceState state) {
            enqueue(Map.of(
                    "type", "state",
                    "state", state
            ));
        }

        private void sendResult(boolean accepted, String message) {
            enqueue(Map.of(
                    "type", "result",
                    "accepted", accepted,
                    "message", message
            ));
        }

        private void readRequests() throws IOException {
            String line;

            while (!closed.get() && (line = input.readLine()) != null) {
                JsonNode request;

                try {
                    request = JSON.readTree(line);
                } catch (JsonProcessingException e) {
                    sendResult(false, "Invalid JSON.");
                    continue;
                }

                if (request == null || !request.isObject()) {
                    sendResult(false, "Expected a JSON object.");
                    continue;
                }

                String type = request.path("type").asText("");

                if ("disconnect".equals(type)) {
                    return;
                }

                JsonNode roundNode = request.path("round");

                if (!roundNode.canConvertToLong()) {
                    sendResult(false, "Missing or invalid round.");
                    continue;
                }

                long round = roundNode.longValue();
                RaceEngine.Result result;

                switch (type) {
                    case "select" -> {
                        JsonNode catNode = request.path(Protocol.CAT_FIELD);

                        if (!catNode.canConvertToInt()) {
                            sendResult(false, "Missing or invalid cat.");
                            continue;
                        }

                        result = engine.select(
                                clientId, round, catNode.intValue());
                    }

                    case "watch" ->
                            result = engine.watchOnly(clientId, round);

                    case "start" ->
                            result = engine.start(clientId, round);

                    case "new_race" ->
                            result = engine.newRace(clientId, round);

                    default -> {
                        sendResult(false, "Unknown command: " + type);
                        continue;
                    }
                }

                sendResult(result.accepted(), result.message());
            }
        }

        @Override
        public void close() {
            if (!closed.compareAndSet(false, true)) {
                return;
            }

            sessions.remove(this);

            try {
                socket.close();
            } catch (IOException ignored) {
            }

            if (writerThread != null) {
                writerThread.interrupt();
            }

            if (clientId != 0) {
                engine.disconnect(clientId);
            }
        }
    }

    @Override
    public void close() throws IOException {
        listener.close();

        for (ClientSession session : List.copyOf(sessions)) {
            session.close();
        }

        handlers.shutdownNow();
        engine.close();
    }

    public static void main(String[] args) throws IOException {
        int port = args.length > 0
                ? Integer.parseInt(args[0])
                : DEFAULT_PORT;

        try (RaceServer server = new RaceServer(port)) {
            System.out.println("Race server listening on port " + port);
            server.serve();
        }
    }
}
