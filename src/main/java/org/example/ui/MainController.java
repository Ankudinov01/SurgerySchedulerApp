package org.example.ui;

import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.example.algorithm.ActivitySelectionSolver;
import org.example.model.ScheduleResult;
import org.example.model.SurgeryRequest;
import org.example.persistence.SurgeryFileRepository;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Main JavaFX view & controller for the Robotic Surgery Operating Room Scheduler.
 */
public final class MainController {

    private static final Pattern NUMERIC_SUFFIX = Pattern.compile("^(.*?)(\\d+)$");

    private final Stage stage;
    private final ActivitySelectionSolver solver = new ActivitySelectionSolver();
    private final SurgeryFileRepository repository = new SurgeryFileRepository();

    private final ObservableList<SurgeryRequest> requests = FXCollections.observableArrayList();

    private ScheduleResult currentResult = ScheduleResult.empty(0);
    private Path currentFile = SurgeryFileRepository.DEFAULT_DATA_FILE;
    private boolean dirty = false;
    private String editingOriginalId = null;

    // Header
    private Label fileIndicatorLabel;

    // Form fields
    private Label formTitleLabel;
    private TextField idField;
    private TextField startField;
    private TextField finishField;
    private TextField descriptionField;
    private Label validationErrorLabel;
    private Button submitRequestBtn;
    private Button deleteSelectedBtn;
    private CheckBox autoSolveCheck;

    // Table & Timeline
    private TableView<SurgeryRequest> requestsTable;
    private TimelineCanvas timelineCanvas;

    public MainController(Stage stage) {
        this.stage = stage;
    }

    public Parent buildRoot() {
        BorderPane root = new BorderPane();

        root.setTop(buildHeaderBar());

        SplitPane mainSplit = new SplitPane();
        mainSplit.setOrientation(Orientation.HORIZONTAL);
        mainSplit.getItems().addAll(buildLeftPane(), buildTimelineCard());
        mainSplit.setDividerPositions(0.42);
        BorderPane.setMargin(mainSplit, new Insets(12, 16, 14, 16));
        root.setCenter(mainSplit);

        loadInitialData();

        return root;
    }

    public void installShortcuts(Scene scene) {
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.S, KeyCombination.CONTROL_DOWN),
                this::handleSave
        );
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.O, KeyCombination.CONTROL_DOWN),
                this::handleOpenCsv
        );
        scene.getAccelerators().put(
                new KeyCodeCombination(KeyCode.F5),
                this::runSolverAndRefresh
        );
    }

    public boolean confirmCloseIfDirty() {
        if (!dirty) {
            return true;
        }
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.initOwner(stage);
        alert.setTitle("Unsaved Changes");
        alert.setHeaderText("You have unsaved surgery request changes.");
        alert.setContentText("Save changes to " + displayFileName(currentFile) + " before exiting?");

        ButtonType saveBtn = new ButtonType("Save & Exit", ButtonBar.ButtonData.YES);
        ButtonType discardBtn = new ButtonType("Exit Without Saving", ButtonBar.ButtonData.NO);
        ButtonType cancelBtn = new ButtonType("Cancel", ButtonBar.ButtonData.CANCEL_CLOSE);
        alert.getButtonTypes().setAll(saveBtn, discardBtn, cancelBtn);

        Optional<ButtonType> choice = alert.showAndWait();
        if (choice.isEmpty() || choice.get() == cancelBtn) {
            return false;
        }
        if (choice.get() == saveBtn) {
            return saveToPath(currentFile);
        }
        return true;
    }

    // =========================================================================
    // UI Builders
    // =========================================================================

    private HBox buildHeaderBar() {
        HBox header = new HBox(8);
        header.getStyleClass().add("header-bar");
        header.setAlignment(Pos.CENTER_LEFT);

        Label iconBadge = new Label("+");
        iconBadge.getStyleClass().add("app-icon-badge");

        Label title = new Label("Robotic Surgery Operating Room");
        title.getStyleClass().add("header-title");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        fileIndicatorLabel = new Label("File: data/surgeries.csv");
        fileIndicatorLabel.getStyleClass().add("file-indicator");

        Button openBtn = new Button("Open CSV");
        openBtn.getStyleClass().add("header-btn");
        openBtn.setOnAction(e -> handleOpenCsv());

        Button saveBtn = new Button("Save");
        saveBtn.getStyleClass().addAll("header-btn", "header-btn-accent");
        saveBtn.setOnAction(e -> handleSave());

        Button saveAsBtn = new Button("Save As...");
        saveAsBtn.getStyleClass().add("header-btn");
        saveAsBtn.setOnAction(e -> handleSaveAs());

        Button exportBtn = new Button("Export Report");
        exportBtn.getStyleClass().add("header-btn");
        exportBtn.setOnAction(e -> handleExportReport());

        Button sampleBtn = new Button("Sample Data");
        sampleBtn.getStyleClass().add("header-btn");
        sampleBtn.setOnAction(e -> handleLoadSampleData());

        header.getChildren().addAll(
                iconBadge, title, spacer,
                fileIndicatorLabel, openBtn, saveBtn, saveAsBtn, exportBtn, sampleBtn
        );
        return header;
    }

    private VBox buildLeftPane() {
        VBox left = new VBox(10);
        left.setMinWidth(410);

        VBox formCard = buildRequestFormCard();
        VBox tableCard = buildRequestsTableCard();
        VBox.setVgrow(tableCard, Priority.ALWAYS);

        left.getChildren().addAll(formCard, tableCard);
        return left;
    }

    private VBox buildRequestFormCard() {
        VBox card = new VBox(8);
        card.getStyleClass().add("card");

        formTitleLabel = new Label("Add Surgery Request");
        formTitleLabel.getStyleClass().add("card-title");

        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(6);

        ColumnConstraints col1 = new ColumnConstraints();
        col1.setPercentWidth(34);
        ColumnConstraints col2 = new ColumnConstraints();
        col2.setPercentWidth(33);
        ColumnConstraints col3 = new ColumnConstraints();
        col3.setPercentWidth(33);
        grid.getColumnConstraints().addAll(col1, col2, col3);

        idField = new TextField();
        idField.setPromptText("SRG-101");
        idField.getStyleClass().add("mono-field");

        startField = new TextField();
        startField.setPromptText("08:30");
        startField.getStyleClass().add("mono-field");

        finishField = new TextField();
        finishField.setPromptText("10:15");
        finishField.getStyleClass().add("mono-field");
        finishField.setOnAction(e -> handleSubmitRequest());

        descriptionField = new TextField();
        descriptionField.setPromptText("Surgery description");
        descriptionField.setOnAction(e -> handleSubmitRequest());

        grid.add(createFieldBox("Request ID", idField), 0, 0);
        grid.add(createFieldBox("Prep Start (s_i)", startField), 1, 0);
        grid.add(createFieldBox("Finish + Sanit. (f_i)", finishField), 2, 0);
        grid.add(createFieldBox("Description", descriptionField), 0, 1, 3, 1);

        validationErrorLabel = new Label();
        validationErrorLabel.getStyleClass().add("validation-error");
        validationErrorLabel.setWrapText(true);
        validationErrorLabel.setVisible(false);
        validationErrorLabel.setManaged(false);
        validationErrorLabel.setMaxWidth(Double.MAX_VALUE);

        submitRequestBtn = new Button("Add Request");
        submitRequestBtn.getStyleClass().add("primary-btn");
        submitRequestBtn.setOnAction(e -> handleSubmitRequest());

        Button clearFormBtn = new Button("New / Clear");
        clearFormBtn.getStyleClass().add("secondary-btn");
        clearFormBtn.setOnAction(e -> resetFormToAddMode());

        deleteSelectedBtn = new Button("Delete");
        deleteSelectedBtn.getStyleClass().add("danger-btn");
        deleteSelectedBtn.setDisable(true);
        deleteSelectedBtn.setOnAction(e -> handleDeleteSelected());

        Region btnSpacer = new Region();
        HBox.setHgrow(btnSpacer, Priority.ALWAYS);

        Button clearAllBtn = new Button("Clear All");
        clearAllBtn.getStyleClass().add("secondary-btn");
        clearAllBtn.setOnAction(e -> handleClearAll());

        HBox actions = new HBox(8, submitRequestBtn, clearFormBtn, deleteSelectedBtn, btnSpacer, clearAllBtn);
        actions.setAlignment(Pos.CENTER_LEFT);

        card.getChildren().addAll(formTitleLabel, grid, validationErrorLabel, actions);
        return card;
    }

    private VBox createFieldBox(String labelText, TextField field) {
        Label label = new Label(labelText);
        label.getStyleClass().add("field-label");
        return new VBox(3, label, field);
    }

    private VBox buildRequestsTableCard() {
        VBox card = new VBox(8);
        card.getStyleClass().add("card");

        Label title = new Label("Submitted Morning Requests");
        title.getStyleClass().add("card-title");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        autoSolveCheck = new CheckBox("Auto-solve");
        autoSolveCheck.setSelected(true);

        Button runBtn = new Button("Run Greedy Algorithm");
        runBtn.getStyleClass().add("primary-btn");
        runBtn.setOnAction(e -> runSolverAndRefresh());

        HBox header = new HBox(10, title, spacer, autoSolveCheck, runBtn);
        header.setAlignment(Pos.CENTER_LEFT);

        requestsTable = new TableView<>(requests);
        requestsTable.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        requestsTable.setPlaceholder(new Label("No surgery requests"));

        TableColumn<SurgeryRequest, String> idCol = new TableColumn<>("ID");
        idCol.setCellValueFactory(d -> new ReadOnlyStringWrapper(d.getValue().id()));
        idCol.setMinWidth(74);
        idCol.setMaxWidth(88);
        idCol.setStyle("-fx-font-family: 'Consolas', monospace; -fx-font-weight: bold;");

        TableColumn<SurgeryRequest, String> descCol = new TableColumn<>("Description");
        descCol.setCellValueFactory(d -> new ReadOnlyStringWrapper(d.getValue().description()));
        descCol.setMinWidth(150);

        TableColumn<SurgeryRequest, String> startCol = new TableColumn<>("s_i");
        startCol.setCellValueFactory(d -> new ReadOnlyStringWrapper(d.getValue().formattedStart()));
        startCol.setMinWidth(58);
        startCol.setMaxWidth(64);
        startCol.setStyle("-fx-font-family: 'Consolas', monospace; -fx-alignment: CENTER;");

        TableColumn<SurgeryRequest, String> finishCol = new TableColumn<>("f_i");
        finishCol.setCellValueFactory(d -> new ReadOnlyStringWrapper(d.getValue().formattedFinish()));
        finishCol.setMinWidth(58);
        finishCol.setMaxWidth(64);
        finishCol.setStyle("-fx-font-family: 'Consolas', monospace; -fx-alignment: CENTER;");

        TableColumn<SurgeryRequest, String> durCol = new TableColumn<>("Dur.");
        durCol.setCellValueFactory(d -> new ReadOnlyStringWrapper(d.getValue().formattedDuration()));
        durCol.setMinWidth(56);
        durCol.setMaxWidth(64);
        durCol.setStyle("-fx-alignment: CENTER;");

        TableColumn<SurgeryRequest, String> statusCol = new TableColumn<>("Status");
        statusCol.setCellValueFactory(d -> new ReadOnlyStringWrapper(
                currentResult.isSelected(d.getValue().id()) ? "Scheduled" : "Skipped"
        ));
        statusCol.setMinWidth(84);
        statusCol.setMaxWidth(92);
        statusCol.setCellFactory(col -> createStatusBadgeCell("Scheduled"));

        requestsTable.getColumns().addAll(List.of(idCol, descCol, startCol, finishCol, durCol, statusCol));

        requestsTable.getSelectionModel().selectedItemProperty().addListener((obs, oldSel, newSel) -> {
            if (newSel != null) {
                populateFormForEditing(newSel);
            } else {
                deleteSelectedBtn.setDisable(true);
            }
        });

        VBox.setVgrow(requestsTable, Priority.ALWAYS);
        card.getChildren().addAll(header, requestsTable);
        return card;
    }

    private VBox buildTimelineCard() {
        VBox card = new VBox(8);
        card.getStyleClass().add("card");

        Label title = new Label("Operating Room Schedule Timeline");
        title.getStyleClass().add("card-title");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label chipSel = new Label("Scheduled (S)");
        chipSel.getStyleClass().add("legend-chip-selected");
        Label chipSkip = new Label("Skipped (Overlap)");
        chipSkip.getStyleClass().add("legend-chip-skipped");

        HBox headerTop = new HBox(8, title, spacer, chipSel, chipSkip);
        headerTop.setAlignment(Pos.CENTER_LEFT);

        timelineCanvas = new TimelineCanvas();
        timelineCanvas.setOnBarClicked(this::selectRequestInTable);

        ScrollPane scrollPane = new ScrollPane(timelineCanvas);
        scrollPane.setFitToWidth(true);
        scrollPane.getStyleClass().add("timeline-scroll");
        VBox.setVgrow(scrollPane, Priority.ALWAYS);

        card.getChildren().addAll(headerTop, scrollPane);
        return card;
    }

    private <T> TableCell<T, String> createStatusBadgeCell(String positiveValue) {
        return new TableCell<>() {
            private final Label badge = new Label();

            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    setText(null);
                } else {
                    badge.setText(item);
                    badge.getStyleClass().removeAll("badge-selected", "badge-skipped");
                    badge.getStyleClass().add(item.equals(positiveValue) ? "badge-selected" : "badge-skipped");
                    setGraphic(badge);
                    setText(null);
                    setAlignment(Pos.CENTER);
                }
            }
        };
    }

    // =========================================================================
    // Data Lifecycle & File Persistence
    // =========================================================================

    private void loadInitialData() {
        Path defaultPath = SurgeryFileRepository.DEFAULT_DATA_FILE;
        if (Files.exists(defaultPath)) {
            try {
                List<SurgeryRequest> loaded = repository.loadFromCsv(defaultPath);
                requests.setAll(loaded);
                currentFile = defaultPath;
                setDirty(false);
                resetFormToAddMode();
                runSolverAndRefresh();
                return;
            } catch (IOException | IllegalArgumentException e) {
                showAlert(Alert.AlertType.WARNING, "Could Not Load Saved File",
                        "Failed to read " + displayFileName(defaultPath) + ": " + e.getMessage());
            }
        }

        requests.clear();
        currentFile = defaultPath;
        setDirty(false);
        resetFormToAddMode();
        runSolverAndRefresh();
    }

    private void handleOpenCsv() {
        FileChooser chooser = createCsvFileChooser("Open Surgery Requests CSV");
        File chosen = chooser.showOpenDialog(stage);
        if (chosen == null) {
            return;
        }
        Path path = chosen.toPath();
        try {
            List<SurgeryRequest> loaded = repository.loadFromCsv(path);
            requests.setAll(loaded);
            currentFile = path;
            setDirty(false);
            resetFormToAddMode();
            runSolverAndRefresh();
        } catch (IOException | IllegalArgumentException e) {
            showAlert(Alert.AlertType.ERROR, "Failed to Open CSV File", e.getMessage());
        }
    }

    private void handleSave() {
        saveToPath(currentFile);
    }

    private void handleSaveAs() {
        FileChooser chooser = createCsvFileChooser("Save Surgery Requests As CSV");
        chooser.setInitialFileName(currentFile.getFileName().toString());
        File chosen = chooser.showSaveDialog(stage);
        if (chosen == null) {
            return;
        }
        Path path = chosen.toPath();
        if (!path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".csv")) {
            path = path.resolveSibling(path.getFileName().toString() + ".csv");
        }
        if (saveToPath(path)) {
            currentFile = path;
            updateFileIndicator();
        }
    }

    private boolean saveToPath(Path path) {
        try {
            repository.saveToCsv(path, new ArrayList<>(requests));
            setDirty(false);
            return true;
        } catch (IOException e) {
            showAlert(Alert.AlertType.ERROR, "Save Failed", "Could not save file: " + e.getMessage());
            return false;
        }
    }

    private void handleExportReport() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export Optimal Operating Room Schedule");
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("Clinical Schedule Report (*.txt)", "*.txt"),
                new FileChooser.ExtensionFilter("Greedy Trace Table (*.csv)", "*.csv")
        );
        chooser.setInitialFileName("optimal_surgery_schedule.txt");
        configureInitialDirectory(chooser);

        File chosen = chooser.showSaveDialog(stage);
        if (chosen == null) {
            return;
        }
        try {
            repository.exportScheduleReport(chosen.toPath(), currentResult);
        } catch (IOException e) {
            showAlert(Alert.AlertType.ERROR, "Export Failed", "Could not export report: " + e.getMessage());
        }
    }

    private void handleLoadSampleData() {
        requests.setAll(SurgeryFileRepository.createSampleMorningRequests());
        setDirty(true);
        resetFormToAddMode();
        runSolverAndRefresh();
    }

    // =========================================================================
    // CRUD Operations & Validation
    // =========================================================================

    private void handleSubmitRequest() {
        clearValidationError();
        String id = idField.getText() == null ? "" : idField.getText().trim();
        String desc = descriptionField.getText() == null ? "" : descriptionField.getText().trim();
        String startText = startField.getText() == null ? "" : startField.getText().trim();
        String finishText = finishField.getText() == null ? "" : finishField.getText().trim();

        SurgeryRequest candidate;
        try {
            candidate = SurgeryRequest.of(id, desc, startText, finishText);
        } catch (IllegalArgumentException e) {
            showValidationError(e.getMessage());
            return;
        }

        for (SurgeryRequest existing : requests) {
            boolean isSelf = editingOriginalId != null && existing.id().equalsIgnoreCase(editingOriginalId);
            if (!isSelf && existing.id().equalsIgnoreCase(candidate.id())) {
                showValidationError("A surgery request with ID \"" + candidate.id() + "\" already exists.");
                return;
            }
        }

        if (editingOriginalId == null) {
            requests.add(candidate);
        } else {
            int idx = findIndexById(editingOriginalId);
            if (idx >= 0) {
                requests.set(idx, candidate);
            } else {
                requests.add(candidate);
            }
        }

        setDirty(true);
        resetFormToAddMode();
        if (autoSolveCheck.isSelected()) {
            runSolverAndRefresh();
        } else {
            requestsTable.refresh();
        }
    }

    private void handleDeleteSelected() {
        SurgeryRequest selected = requestsTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        requests.remove(selected);
        setDirty(true);
        resetFormToAddMode();
        if (autoSolveCheck.isSelected()) {
            runSolverAndRefresh();
        }
    }

    private void handleClearAll() {
        if (requests.isEmpty()) {
            return;
        }
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.initOwner(stage);
        confirm.setTitle("Clear All Requests");
        confirm.setHeaderText("Remove all " + requests.size() + " morning surgery requests?");
        if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
            return;
        }

        requests.clear();
        setDirty(true);
        resetFormToAddMode();
        runSolverAndRefresh();
    }

    private void populateFormForEditing(SurgeryRequest req) {
        clearValidationError();
        editingOriginalId = req.id();
        formTitleLabel.setText("Editing Surgery Request: " + req.id());
        idField.setText(req.id());
        descriptionField.setText(req.description());
        startField.setText(req.formattedStart());
        finishField.setText(req.formattedFinish());
        submitRequestBtn.setText("Update Request");
        deleteSelectedBtn.setDisable(false);
    }

    private void resetFormToAddMode() {
        clearValidationError();
        editingOriginalId = null;
        requestsTable.getSelectionModel().clearSelection();
        formTitleLabel.setText("Add Surgery Request");
        idField.setText(suggestNextId());
        descriptionField.clear();
        startField.clear();
        finishField.clear();
        submitRequestBtn.setText("Add Request");
        deleteSelectedBtn.setDisable(true);
    }

    private String suggestNextId() {
        int maxNum = 100;
        String prefix = "SRG-";
        for (SurgeryRequest req : requests) {
            Matcher matcher = NUMERIC_SUFFIX.matcher(req.id());
            if (matcher.matches()) {
                try {
                    int num = Integer.parseInt(matcher.group(2));
                    if (num > maxNum) {
                        maxNum = num;
                        prefix = matcher.group(1);
                    }
                } catch (NumberFormatException ignored) {
                    // Keep default numbering
                }
            }
        }
        return prefix + (maxNum + 1);
    }

    private void selectRequestInTable(SurgeryRequest target) {
        int idx = findIndexById(target.id());
        if (idx >= 0) {
            requestsTable.getSelectionModel().select(idx);
            requestsTable.scrollTo(idx);
        }
    }

    private int findIndexById(String id) {
        for (int i = 0; i < requests.size(); i++) {
            if (requests.get(i).id().equalsIgnoreCase(id)) {
                return i;
            }
        }
        return -1;
    }

    // =========================================================================
    // Solver Execution & UI Refresh
    // =========================================================================

    private void runSolverAndRefresh() {
        currentResult = solver.solve(new ArrayList<>(requests));
        requestsTable.refresh();
        timelineCanvas.setScheduleResult(currentResult, -1);
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private void setDirty(boolean isDirty) {
        this.dirty = isDirty;
        updateFileIndicator();
    }

    private void updateFileIndicator() {
        String name = displayFileName(currentFile);
        fileIndicatorLabel.setText(dirty ? "File: " + name + " *" : "File: " + name);
        fileIndicatorLabel.getStyleClass().remove("file-indicator-dirty");
        if (dirty) {
            fileIndicatorLabel.getStyleClass().add("file-indicator-dirty");
        }
    }

    private void showValidationError(String message) {
        validationErrorLabel.setText(message);
        validationErrorLabel.setVisible(true);
        validationErrorLabel.setManaged(true);
    }

    private void clearValidationError() {
        validationErrorLabel.setText("");
        validationErrorLabel.setVisible(false);
        validationErrorLabel.setManaged(false);
    }

    private FileChooser createCsvFileChooser(String title) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(title);
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("CSV Surgery Files (*.csv)", "*.csv"),
                new FileChooser.ExtensionFilter("All Files (*.*)", "*.*")
        );
        configureInitialDirectory(chooser);
        return chooser;
    }

    private void configureInitialDirectory(FileChooser chooser) {
        Path parent = currentFile.toAbsolutePath().getParent();
        if (parent != null && Files.isDirectory(parent)) {
            chooser.setInitialDirectory(parent.toFile());
        } else {
            Path cwd = Path.of("").toAbsolutePath();
            if (Files.isDirectory(cwd)) {
                chooser.setInitialDirectory(cwd.toFile());
            }
        }
    }

    private String displayFileName(Path path) {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        Path abs = path.toAbsolutePath().normalize();
        if (abs.startsWith(cwd)) {
            return cwd.relativize(abs).toString().replace('\\', '/');
        }
        return abs.getFileName().toString();
    }

    private void showAlert(Alert.AlertType type, String title, String content) {
        Alert alert = new Alert(type);
        alert.initOwner(stage);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(content);
        alert.showAndWait();
    }
}
