package org.example;

import javafx.application.Application;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.example.ui.MainController;

import java.net.URL;

/**
 * JavaFX Application entry point for the Robotic Surgery Operating Room Scheduler.
 */
public class SurgerySchedulerApp extends Application {

    @Override
    public void start(Stage primaryStage) {
        MainController controller = new MainController(primaryStage);
        Parent root = controller.buildRoot();

        Scene scene = new Scene(root, 1340, 820);
        URL cssUrl = getClass().getResource("/styles/app.css");
        if (cssUrl != null) {
            scene.getStylesheets().add(cssUrl.toExternalForm());
        }
        controller.installShortcuts(scene);

        primaryStage.setTitle("Robotic Surgery Operating Room — Activity Selection Scheduler");
        primaryStage.setMinWidth(1040);
        primaryStage.setMinHeight(680);
        primaryStage.setScene(scene);
        primaryStage.setOnCloseRequest(event -> {
            if (!controller.confirmCloseIfDirty()) {
                event.consume();
            }
        });
        primaryStage.show();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
