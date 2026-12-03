package cop4027.catrace.client;

import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

/** Placeholder JavaFX window so RaceClient compiles. Replace with the real race UI. */
public class RaceWindow extends Application {

    @Override
    public void start(Stage stage) {
        stage.setTitle("Network Horse Race");
        stage.setScene(new Scene(new StackPane(new Label("Race client coming soon")), 820, 560));
        stage.show();
    }
}
