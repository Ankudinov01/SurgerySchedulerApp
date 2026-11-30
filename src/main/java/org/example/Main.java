package org.example;

import javafx.application.Application;

/**
 * Non-Application launcher class so running {@code org.example.Main} directly from
 * IntelliJ IDEA or classpath works smoothly without requiring manual JavaFX VM module options.
 */
public class Main {

    public static void main(String[] args) {
        Application.launch(SurgerySchedulerApp.class, args);
    }
}
