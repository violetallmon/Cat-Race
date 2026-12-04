
package cop4027.catrace.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

public class RaceWindow extends Application {

    private static final int HORSE_COUNT = 6;
    private static final int SERVER_PORT = 55000;

    private final ObjectMapper json = new ObjectMapper();

    // Connection and race information
    private ClientConnection connection;
    private boolean closing = false;

    private int clientId = 0;
    private long currentRound = -1;
    private long latestRevision = -1;
    private String currentPhase = "";

    // Display labels
    private final Label connectionLabel = new Label("Disconnected");
    private final Label roundLabel = new Label("Waiting for server");
    private final Label countdownLabel = new Label("Countdown: --");
    private final Label playerLabel = new Label("No client ID assigned");
    private final Label resultLabel = new Label("Race has not started");
    private final Label feedbackLabel = new Label("");

    // Horse lanes
    private final ProgressBar[] horseBars =
            new ProgressBar[HORSE_COUNT];

    private final Label[] horseOwners =
            new Label[HORSE_COUNT];

    // Controls
    private final ComboBox<Integer> horseChoice = new ComboBox<>();

    private final Button selectButton = new Button("Select Horse");
    private final Button watchButton = new Button("Watch Only");
    private final Button startButton = new Button("Start");
    private final Button newRaceButton = new Button("New Race");

    @Override
    public void start(Stage stage) {

        Label title = new Label("Network Horse Race");
        title.setStyle(
                "-fx-font-size: 24px; -fx-font-weight: bold;");

        HBox statusRow = new HBox(
                25,
                connectionLabel,
                roundLabel,
                countdownLabel
        );
        statusRow.setAlignment(Pos.CENTER_LEFT);

        // Build six horse lanes
        VBox lanes = new VBox(12);

        for (int i = 0; i < HORSE_COUNT; i++) {

            Label horseName = new Label("Horse " + (i + 1));
            horseName.setMinWidth(65);

            horseBars[i] = new ProgressBar(0);
            horseBars[i].setPrefWidth(420);

            horseOwners[i] = new Label("Available");
            horseOwners[i].setMinWidth(100);

            HBox lane = new HBox(
                    12,
                    horseName,
                    horseBars[i],
                    horseOwners[i]
            );

            lane.setAlignment(Pos.CENTER_LEFT);
            lanes.getChildren().add(lane);
        }

        // Horse selection dropdown
        horseChoice.getItems().addAll(
                java.util.List.of(1, 2, 3, 4, 5, 6)
        );
        horseChoice.setPromptText("Choose horse");

        // Button actions
        selectButton.setOnAction(event -> {
            Integer horse = horseChoice.getValue();

            if (horse != null) {
                sendRequest("select", horse);
            }
        });

        watchButton.setOnAction(event ->
                sendRequest("watch", null));

        startButton.setOnAction(event ->
                sendRequest("start", null));

        newRaceButton.setOnAction(event ->
                sendRequest("new_race", null));

        horseChoice.setOnAction(event -> updateControls());

        HBox controls = new HBox(
                10,
                horseChoice,
                selectButton,
                watchButton,
                startButton,
                newRaceButton
        );

        controls.setAlignment(Pos.CENTER_LEFT);

        VBox root = new VBox(
                20,
                title,
                statusRow,
                playerLabel,
                lanes,
                controls,
                resultLabel,
                feedbackLabel
        );

        root.setPadding(new Insets(20));

        stage.setTitle("Network Horse Race");
        stage.setScene(new Scene(root, 850, 540));

        updateControls();

        // Close the TCP connection when the window closes
        stage.setOnCloseRequest(event -> {
            closing = true;

            if (connection != null) {
                connection.close();
                connection = null;
            }
        });

        stage.show();

        // Connect after the window appears
        connectToServer();
    }

    // Connect without freezing JavaFX
    private void connectToServer() {

        connectionLabel.setText("Connecting...");

        Thread connector = new Thread(() -> {

            try {
                ClientConnection client = new ClientConnection(
                        "localhost",
                        SERVER_PORT,

                        // Incoming server messages
                        message -> Platform.runLater(
                                () -> handleMessage(message)),

                        // Connection lost
                        reason -> Platform.runLater(() -> {
                            if (!closing) {
                                connection = null;
                                currentPhase = "";
                                connectionLabel.setText(reason);
                                feedbackLabel.setText(
                                        "Connection to server lost.");
                                updateControls();
                            }
                        })
                );

                Platform.runLater(() -> {

                    if (closing) {
                        client.close();
                        return;
                    }

                    connection = client;
                    connectionLabel.setText("Connected");
                    updateControls();
                });

            } catch (IOException e) {

                Platform.runLater(() -> {

                    if (!closing) {
                        connectionLabel.setText(
                                "Connection failed");
                        feedbackLabel.setText(e.getMessage());
                        updateControls();
                    }
                });
            }

        }, "client-connector");

        connector.setDaemon(true);
        connector.start();
    }

    // Send a JSON request to the server
    private void sendRequest(String type, Integer horse) {

        if (connection == null || currentRound < 0) {
            return;
        }

        ObjectNode request = json.createObjectNode();

        request.put("type", type);
        request.put("round", currentRound);

        if (horse != null) {
            request.put("horse", horse);
        }

        connection.send(request.toString());
    }

    // Handle JSON messages received from the server
    private void handleMessage(String message) {

        if (closing) {
            return;
        }

        try {
            JsonNode data = json.readTree(message);

            if (data == null) {
                return;
            }

            String type = data.path("type").asText("");

            switch (type) {

                case "identity" -> {
                    clientId = data.path("clientId").asInt();
                    playerLabel.setText("Client " + clientId);
                }

                case "state" -> {
                    JsonNode state = data.path("state");
                    updateRaceState(state);
                }

                case "result" -> {
                    boolean accepted =
                            data.path("accepted").asBoolean(false);

                    String response =
                            data.path("message").asText("");

                    feedbackLabel.setText(
                            (accepted ? "OK: " : "Error: ")
                            + response
                    );
                }

                default -> {
                    feedbackLabel.setText(
                            "Unknown server message: " + type);
                }
            }

        } catch (IOException e) {
            feedbackLabel.setText(
                    "Could not read server message.");
        }
    }

    // Display the latest race snapshot
    private void updateRaceState(JsonNode state) {

        if (!state.isObject()) {
            return;
        }

        long round = state.path("round").asLong(-1);
        long revision = state.path("revision").asLong(-1);

        // Ignore stale updates
        if (round < currentRound ||
                (round == currentRound
                        && revision <= latestRevision)) {
            return;
        }

        boolean newRound = round != currentRound;

        currentRound = round;
        latestRevision = revision;

        currentPhase = state.path("phase").asText("");

        int countdown =
                state.path("countdownSeconds").asInt(-1);

        roundLabel.setText(
                "Round " + currentRound + " - " + currentPhase);

        countdownLabel.setText(countdown >= 0
                ? "Countdown: " + countdown
                : "Countdown: --");

        JsonNode positions = state.path("positions");
        JsonNode owners = state.path("owners");

        int myHorse = 0;

        // Update all six horses
        for (int i = 0; i < HORSE_COUNT; i++) {

            int position = positions.path(i).asInt(0);
            int owner = owners.path(i).asInt(0);

            double progress = Math.max(
                    0.0,
                    Math.min(1.0, position / 100.0)
            );

            horseBars[i].setProgress(progress);

            horseOwners[i].setText(
                    owner == 0
                    ? "Available"
                    : "Client " + owner
            );

            if (owner == clientId && clientId != 0) {
                myHorse = i + 1;
            }
        }

        if (clientId != 0) {

            if (myHorse > 0) {
                playerLabel.setText(
                        "Client " + clientId
                        + " - Horse " + myHorse);
            } else {
                playerLabel.setText(
                        "Client " + clientId
                        + " - Spectating");
            }
        }

        // Clear old messages when a new round begins
        if (newRound) {
            feedbackLabel.setText("");
        }

        // Display the result
        if ("FINISHED".equals(currentPhase)) {

            int winnerHorse =
                    state.path("winnerHorse").asInt();

            int winnerClient =
                    state.path("winnerClient").asInt();

            long elapsedMillis =
                    state.path("elapsedMillis").asLong();

            String winnerMessage;

            if (winnerClient == 0) {
                winnerMessage = "No client wins.";
            } else {
                winnerMessage =
                        "Client " + winnerClient + " wins!";
            }

            resultLabel.setText(
                    "Horse " + winnerHorse + " wins! "
                    + winnerMessage
                    + " Race time: "
                    + String.format(
                            java.util.Locale.US,
                            "%.2f",
                            elapsedMillis / 1000.0)
                    + " seconds"
            );

        } else if ("RUNNING".equals(currentPhase)) {

            resultLabel.setText("Race in progress!");

        } else {

            resultLabel.setText(
                    "Waiting for the race to start...");
        }

        updateControls();
    }

    // Enable buttons only when their actions are allowed
    private void updateControls() {

        boolean connected = connection != null;

        boolean waiting = connected
                && "WAITING".equals(currentPhase);

        boolean finished = connected
                && "FINISHED".equals(currentPhase);

        horseChoice.setDisable(!waiting);

        selectButton.setDisable(
                !waiting || horseChoice.getValue() == null);

        watchButton.setDisable(!waiting);
        startButton.setDisable(!waiting);

        newRaceButton.setDisable(!finished);
    }
}
