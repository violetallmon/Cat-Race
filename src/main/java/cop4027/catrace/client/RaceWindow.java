
package cop4027.catrace.client;

import cop4027.catrace.protocol.Protocol;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Line;
import javafx.scene.shape.Rectangle;
import javafx.stage.Stage;

public class RaceWindow extends Application {

    private static final int CAT_COUNT = 6;
    private static final int DEFAULT_PORT = 55000;

    // Track dimensions
    private static final double TRACK_WIDTH = 440;
    private static final double TRACK_HEIGHT = 38;
    private static final double START_X = 14;
    private static final double FINISH_X = 410;
    private static final double RACER_WIDTH = 26;
    
    private static final String[] CAT_PHOTOS = {
    		"Eliza.jpg",
    		"Hamilton.jpg",
    		"Nino.jpg",
    		"Sansa.jpg",
    		"SweetPea.jpg",
    		"angelica.jpg"
    };

    private final ObjectMapper json = new ObjectMapper();

    private ClientConnection connection;
    private boolean closing = false;

    private int clientId = 0;
    private long currentRound = -1;
    private long latestRevision = -1;
    private String currentPhase = "";

    private final Label connectionLabel = new Label("Disconnected");
    private final Label roundLabel = new Label("Waiting for server");
    private final Label countdownLabel = new Label("Countdown: --");
    private final Label playerLabel = new Label("No client ID assigned");
    private final Label resultLabel = new Label("Race has not started");
    private final Label feedbackLabel = new Label("");

    private final StackPane[] racers = new StackPane[CAT_COUNT];
    private final Label[] catOwners = new Label[CAT_COUNT];

    private final Color[] colors = {
        Color.web("#D35454"),
        Color.web("#397BC6"),
        Color.web("#3B9C70"),
        Color.web("#A367C7"),
        Color.web("#D98B30"),
        Color.web("#3B9C9F")
    };

    private final ComboBox<Integer> catChoice = new ComboBox<>();

    private final Button selectButton = new Button("Select Cat");
    private final Button watchButton = new Button("Watch Only");
    private final Button startButton = new Button("Start");
    private final Button newRaceButton = new Button("New Race");

    @Override
    public void start(Stage stage) {

        Label title = new Label("Network Cat Race");
        title.setStyle("-fx-font-size: 24px; -fx-font-weight: bold;");

        HBox statusRow = new HBox(22,
                connectionLabel, roundLabel, countdownLabel);
        statusRow.setAlignment(Pos.CENTER_LEFT);

        // Labels above the racing tracks
        Pane trackHeader = new Pane();
        trackHeader.setPrefSize(TRACK_WIDTH, 22);
        trackHeader.setMinSize(TRACK_WIDTH, 22);

        Label startText = new Label("START");
        startText.setLayoutX(START_X);
        startText.setStyle("-fx-font-weight: bold;");

        Label finishText = new Label("FINISH");
        finishText.setLayoutX(FINISH_X - 25);
        finishText.setStyle("-fx-font-weight: bold;");

        trackHeader.getChildren().addAll(startText, finishText);

        Label headerSpacer = new Label("");
        headerSpacer.setMinWidth(70);

        HBox trackLabels = new HBox(12,
                headerSpacer, trackHeader);

        VBox lanes = new VBox(10);

        for (int i = 0; i < CAT_COUNT; i++) {

            final int catNumber = i + 1;

            Label catName = new Label("Cat " + catNumber);
            catName.setMinWidth(70);

            Pane track = new Pane();
            track.setPrefSize(TRACK_WIDTH, TRACK_HEIGHT);
            track.setMinSize(TRACK_WIDTH, TRACK_HEIGHT);
            track.setMaxSize(TRACK_WIDTH, TRACK_HEIGHT);

            track.setStyle(
                    "-fx-background-color: #E9EDF2;" +
                    "-fx-background-radius: 6;"
            );

            // Starting line
            Line startLine = new Line(
                    START_X, 0, START_X, TRACK_HEIGHT);
            startLine.setStroke(Color.DARKGRAY);
            startLine.setStrokeWidth(2);

            // Finish line
            Line finishLine = new Line(
                    FINISH_X, 0, FINISH_X, TRACK_HEIGHT);
            finishLine.setStroke(Color.BLACK);
            finishLine.setStrokeWidth(3);
            finishLine.getStrokeDashArray().addAll(6.0, 4.0);

            // A numbered, colored racing marker
            Rectangle shape = new Rectangle(
                    RACER_WIDTH, 26, colors[i]);
            shape.setArcWidth(8);
            shape.setArcHeight(8);

            Label number = new Label(
                    String.valueOf(catNumber));
            number.setTextFill(Color.WHITE);
            number.setStyle("-fx-font-weight: bold;");

            StackPane racer = new StackPane(shape, number);
            

java.net.URL photoUrl = getClass().getResource("/" + CAT_PHOTOS[i]);

if (photoUrl != null) {
    ImageView photo = new ImageView(new Image(photoUrl.toExternalForm()));
    photo.setFitWidth(RACER_WIDTH);
    photo.setFitHeight(26);
    photo.setPreserveRatio(false);
    racer.getChildren().add(photo);
}

            
            racer.setLayoutX(START_X);
            racer.setLayoutY(6);

            racers[i] = racer;

            track.getChildren().addAll(
                    startLine, finishLine, racer);

            catOwners[i] = new Label("Available");
            catOwners[i].setMinWidth(110);

            HBox lane = new HBox(
                    12, catName, track, catOwners[i]);
            lane.setAlignment(Pos.CENTER_LEFT);

            lanes.getChildren().add(lane);
        }

        catChoice.getItems().addAll(
                List.of(1, 2, 3, 4, 5, 6));
        catChoice.setPromptText("Choose cat");

        selectButton.setOnAction(event -> {
            Integer cat = catChoice.getValue();

            if (cat != null) {
                sendRequest("select", cat);
            }
        });

        watchButton.setOnAction(event ->
                sendRequest("watch", null));

        startButton.setOnAction(event ->
                sendRequest("start", null));

        newRaceButton.setOnAction(event ->
                sendRequest("new_race", null));

        catChoice.setOnAction(event -> updateControls());

        HBox controls = new HBox(
                10,
                catChoice,
                selectButton,
                watchButton,
                startButton,
                newRaceButton
        );
        controls.setAlignment(Pos.CENTER_LEFT);

        resultLabel.setStyle("-fx-font-weight: bold;");
        feedbackLabel.setWrapText(true);

        VBox root = new VBox(
                15,
                title,
                statusRow,
                playerLabel,
                trackLabels,
                lanes,
                controls,
                resultLabel,
                feedbackLabel
        );

        root.setPadding(new Insets(20));

        stage.setTitle("Network Cat Race");
        stage.setScene(new Scene(root, 900, 590));

        updateControls();

        stage.setOnCloseRequest(event -> {
            closing = true;

            if (connection != null) {
                connection.close();
                connection = null;
            }
        });

        stage.show();

        // Optional Eclipse program arguments: host port
        List<String> args = getParameters().getRaw();

        String host = args.size() >= 1
                ? args.get(0) : "localhost";

        int port = DEFAULT_PORT;

        if (args.size() >= 2) {
            try {
                port = Integer.parseInt(args.get(1));

                if (port < 1 || port > 65535) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException e) {
                connectionLabel.setText("Invalid server port");
                return;
            }
        }

        connectToServer(host, port);
    }

    private void connectToServer(String host, int port) {

        connectionLabel.setText("Connecting...");

        Thread connector = new Thread(() -> {
            try {
                ClientConnection client = new ClientConnection(
                        host,
                        port,
                        message -> Platform.runLater(
                                () -> handleMessage(message)),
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

    private void sendRequest(String type, Integer cat) {

        if (connection == null || currentRound < 0) {
            return;
        }

        ObjectNode request = json.createObjectNode();

        request.put("type", type);
        request.put("round", currentRound);

        if (cat != null) {
            request.put(Protocol.CAT_FIELD, cat);
        }

        connection.send(request.toString());
    }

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

                case "state" ->
                        updateRaceState(data.path("state"));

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

                default -> feedbackLabel.setText(
                        "Unknown message: " + type);
            }

        } catch (IOException e) {
            feedbackLabel.setText(
                    "Could not read server message.");
        }
    }

    private void updateRaceState(JsonNode state) {

        if (!state.isObject()) {
            return;
        }

        long round = state.path("round").asLong(-1);
        long revision = state.path("revision").asLong(-1);

        // Prevent old updates from replacing new ones
        if (round < currentRound ||
                (round == currentRound &&
                 revision <= latestRevision)) {
            return;
        }

        boolean newRound = round != currentRound;

        currentRound = round;
        latestRevision = revision;
        currentPhase = state.path("phase").asText("");

        int countdown =
                state.path("countdownSeconds").asInt(-1);

        roundLabel.setText(
                "Round " + round + " - " + currentPhase);

        countdownLabel.setText(countdown >= 0
                ? "Countdown: " + countdown
                : "Countdown: --");

        JsonNode positions = state.path("positions");
        JsonNode owners = state.path("owners");

        int myCat = 0;

        for (int i = 0; i < CAT_COUNT; i++) {

            int position = positions.path(i).asInt(0);
            int owner = owners.path(i).asInt(0);

            // Convert position 0-100 into movement
            double progress = Math.max(
                    0.0,
                    Math.min(1.0, position / 100.0)
            );

            double distance =
                    FINISH_X - RACER_WIDTH - START_X;

            racers[i].setTranslateX(progress * distance);

            catOwners[i].setText(owner == 0
                    ? "Available"
                    : "Client " + owner);

            if (owner == clientId && clientId != 0) {
                myCat = i + 1;
            }
        }

        if (clientId != 0) {
            playerLabel.setText(myCat > 0
                    ? "Client " + clientId
                      + " - Cat " + myCat
                    : "Client " + clientId
                      + " - Spectating");
        }

        if (newRound) {
            feedbackLabel.setText("");
        }

        if ("FINISHED".equals(currentPhase)) {

            int winnerCat =
                    state.path("winnerCat").asInt();

            int winnerClient =
                    state.path("winnerClient").asInt();

            long elapsedMillis =
                    state.path("elapsedMillis").asLong();

            String winnerMessage = winnerClient == 0
                    ? "No client wins."
                    : "Client " + winnerClient + " wins!";

            resultLabel.setText(
                    "Cat " + winnerCat + " wins! "
                    + winnerMessage
                    + " Race time: "
                    + String.format(
                            Locale.US,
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

    private void updateControls() {

        boolean connected = connection != null;

        boolean waiting = connected
                && "WAITING".equals(currentPhase);

        boolean finished = connected
                && "FINISHED".equals(currentPhase);

        catChoice.setDisable(!waiting);

        selectButton.setDisable(
                !waiting || catChoice.getValue() == null);

        watchButton.setDisable(!waiting);
        startButton.setDisable(!waiting);

        newRaceButton.setDisable(!finished);
    }
}
