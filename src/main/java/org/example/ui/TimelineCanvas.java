package org.example.ui;

import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Tooltip;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;
import javafx.util.Duration;
import org.example.model.AlgorithmStep;
import org.example.model.ScheduleResult;
import org.example.model.SurgeryRequest;
import org.example.util.TimeUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Interactive Gantt timeline visualizing:
 * <ol>
 *     <li>The single Robotic Surgery Operating Room optimal schedule ({@code S}) — non-overlapping.</li>
 *     <li>All submitted morning surgery requests sorted by finish time ({@code f_1 <= ... <= f_n}).</li>
 *     <li>Optional step-by-step Greedy walkthrough highlighting the active decision and {@code lastFinish} threshold.</li>
 * </ol>
 */
public final class TimelineCanvas extends Pane {

    private static final double LEFT_GUTTER = 126.0;
    private static final double RIGHT_PADDING = 24.0;
    private static final double AXIS_TOP = 26.0;
    private static final double OPTIMAL_LANE_HEIGHT = 40.0;
    private static final double SECTION_GAP = 32.0;
    private static final double ROW_HEIGHT = 27.0;
    private static final double ROW_GAP = 5.0;
    private static final double BOTTOM_PADDING = 18.0;

    private static final Color COLOR_BG = Color.web("#FFFFFF");
    private static final Color COLOR_GRID = Color.web("#E2E8F0");
    private static final Color COLOR_AXIS_TEXT = Color.web("#64748B");
    private static final Color COLOR_LABEL_TEXT = Color.web("#1E293B");
    private static final Color COLOR_OPTIMAL_TRACK = Color.web("#F0FDFA");
    private static final Color COLOR_OPTIMAL_BORDER = Color.web("#99F6E4");
    private static final Color COLOR_SELECTED_FILL = Color.web("#0D9488");
    private static final Color COLOR_SELECTED_STROKE = Color.web("#0F766E");
    private static final Color COLOR_SKIPPED_FILL = Color.web("#E2E8F0");
    private static final Color COLOR_SKIPPED_STROKE = Color.web("#CBD5E1");
    private static final Color COLOR_SKIPPED_ACCENT = Color.web("#E11D48");
    private static final Color COLOR_ACTIVE_RING = Color.web("#F59E0B");
    private static final Color COLOR_LAST_FINISH = Color.web("#D97706");

    private final Canvas canvas = new Canvas(680, 260);
    private final Tooltip hoverTooltip = new Tooltip();
    private final List<BarHitbox> hitboxes = new ArrayList<>();

    private ScheduleResult result = ScheduleResult.empty(0);
    private int activeStepIndex = -1; // -1 = show all steps; 0..n-1 = walkthrough step
    private String hoveredId = null;
    private Consumer<SurgeryRequest> onBarClicked;

    public TimelineCanvas() {
        getChildren().add(canvas);
        setMinHeight(200);

        hoverTooltip.setShowDelay(Duration.millis(80));
        hoverTooltip.setHideDelay(Duration.millis(120));
        hoverTooltip.setAutoHide(true);

        canvas.setOnMouseMoved(this::handleMouseMoved);
        canvas.setOnMouseExited(e -> {
            hoveredId = null;
            Tooltip.uninstall(canvas, hoverTooltip);
            redraw();
        });
        canvas.setOnMouseClicked(this::handleMouseClicked);
    }

    @Override
    protected double computeMinWidth(double height) {
        return 460.0;
    }

    @Override
    protected double computePrefWidth(double height) {
        return 560.0;
    }

    @Override
    protected void layoutChildren() {
        super.layoutChildren();
        double targetWidth = Math.max(460.0, getWidth());
        double targetHeight = computeNeededHeight();
        if (Math.abs(canvas.getWidth() - targetWidth) > 0.5
                || Math.abs(canvas.getHeight() - targetHeight) > 0.5) {
            canvas.setWidth(targetWidth);
            canvas.setHeight(targetHeight);
            redraw();
        }
    }

    public void setOnBarClicked(Consumer<SurgeryRequest> listener) {
        this.onBarClicked = listener;
    }

    public void setScheduleResult(ScheduleResult result, int activeStepIndex) {
        this.result = result == null ? ScheduleResult.empty(0) : result;
        this.activeStepIndex = activeStepIndex;
        updateCanvasDimensionsAndRedraw();
    }

    public void setActiveStepIndex(int activeStepIndex) {
        this.activeStepIndex = activeStepIndex;
        redraw();
    }

    private double computeNeededHeight() {
        int rows = Math.max(1, result.steps().size());
        double neededHeight = AXIS_TOP
                + OPTIMAL_LANE_HEIGHT
                + SECTION_GAP
                + rows * (ROW_HEIGHT + ROW_GAP)
                + BOTTOM_PADDING;
        return Math.max(210.0, neededHeight);
    }

    private void updateCanvasDimensionsAndRedraw() {
        double targetWidth = Math.max(460.0, getWidth());
        double targetHeight = computeNeededHeight();

        canvas.setWidth(targetWidth);
        canvas.setHeight(targetHeight);
        setPrefHeight(targetHeight);
        setMinHeight(targetHeight);
        redraw();
    }

    public void redraw() {
        GraphicsContext gc = canvas.getGraphicsContext2D();
        double w = canvas.getWidth();
        double h = canvas.getHeight();
        hitboxes.clear();

        // Clear background
        gc.setFill(COLOR_BG);
        gc.fillRect(0, 0, w, h);

        List<AlgorithmStep> steps = result.steps();
        if (steps.isEmpty()) {
            gc.setFill(COLOR_AXIS_TEXT);
            gc.setFont(Font.font("Segoe UI", FontWeight.NORMAL, 13));
            gc.setTextAlign(TextAlignment.CENTER);
            gc.fillText("No surgery requests", w / 2.0, h / 2.0);
            gc.setTextAlign(TextAlignment.LEFT);
            return;
        }

        // Compute dynamic hour axis bounds
        int minStart = Integer.MAX_VALUE;
        int maxFinish = Integer.MIN_VALUE;
        for (AlgorithmStep step : steps) {
            minStart = Math.min(minStart, step.activity().startMinutes());
            maxFinish = Math.max(maxFinish, step.activity().finishMinutes());
        }

        int axisStartHour = Math.max(0, (minStart / 60));
        int axisEndHour = Math.min(24, (maxFinish + 59) / 60);
        if (axisEndHour <= axisStartHour) {
            axisEndHour = Math.min(24, axisStartHour + 1);
        }
        int axisStartMin = axisStartHour * 60;
        int axisEndMin = axisEndHour * 60;
        int totalMinutes = Math.max(60, axisEndMin - axisStartMin);

        double plotX = LEFT_GUTTER;
        double plotW = Math.max(120.0, w - LEFT_GUTTER - RIGHT_PADDING);

        // Draw vertical hour gridlines and axis labels
        int hourSpan = axisEndHour - axisStartHour;
        int labelStepHours = hourSpan > 16 ? 2 : 1;

        gc.setFont(Font.font("Consolas", FontWeight.NORMAL, 11));
        for (int hour = axisStartHour; hour <= axisEndHour; hour++) {
            double x = mapMinuteToX(hour * 60, axisStartMin, totalMinutes, plotX, plotW);

            gc.setStroke(COLOR_GRID);
            gc.setLineWidth(1.0);
            gc.setLineDashes(0);
            gc.strokeLine(x, AXIS_TOP, x, h - BOTTOM_PADDING + 4);

            if ((hour - axisStartHour) % labelStepHours == 0 || hour == axisEndHour) {
                gc.setFill(COLOR_AXIS_TEXT);
                gc.setTextAlign(TextAlignment.CENTER);
                gc.fillText(String.format("%02d:00", hour), x, AXIS_TOP - 8);
            }
        }
        gc.setTextAlign(TextAlignment.LEFT);

        // ------------------------------------------------------------------
        // Band 1: Single Robotic Operating Room Optimal Schedule (S)
        // ------------------------------------------------------------------
        double optY = AXIS_TOP + 4;
        gc.setFill(COLOR_OPTIMAL_TRACK);
        gc.fillRoundRect(plotX, optY, plotW, OPTIMAL_LANE_HEIGHT, 6, 6);
        gc.setStroke(COLOR_OPTIMAL_BORDER);
        gc.setLineWidth(1.0);
        gc.strokeRoundRect(plotX, optY, plotW, OPTIMAL_LANE_HEIGHT, 6, 6);

        gc.setFill(Color.web("#0F766E"));
        gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, 11.5));
        gc.fillText("OR Room (S)", 12, optY + 17);
        gc.setFill(COLOR_AXIS_TEXT);
        gc.setFont(Font.font("Segoe UI", FontWeight.NORMAL, 10.5));
        gc.fillText("Optimal Schedule", 12, optY + 32);

        int maxVisibleIndex = activeStepIndex < 0 ? steps.size() - 1 : Math.min(activeStepIndex, steps.size() - 1);

        for (int idx = 0; idx <= maxVisibleIndex; idx++) {
            AlgorithmStep step = steps.get(idx);
            if (!step.selected()) {
                continue;
            }
            SurgeryRequest req = step.activity();
            double bx = mapMinuteToX(req.startMinutes(), axisStartMin, totalMinutes, plotX, plotW);
            double bx2 = mapMinuteToX(req.finishMinutes(), axisStartMin, totalMinutes, plotX, plotW);
            double bw = Math.max(4.0, bx2 - bx);
            double by = optY + 5;
            double bh = OPTIMAL_LANE_HEIGHT - 10;

            boolean isActive = (idx == activeStepIndex);
            boolean isHovered = req.id().equals(hoveredId);

            gc.setFill(isHovered ? Color.web("#0F766E") : COLOR_SELECTED_FILL);
            gc.fillRoundRect(bx, by, bw, bh, 5, 5);
            gc.setStroke(isActive ? COLOR_ACTIVE_RING : COLOR_SELECTED_STROKE);
            gc.setLineWidth(isActive ? 2.5 : 1.0);
            gc.strokeRoundRect(bx, by, bw, bh, 5, 5);

            drawBarLabel(gc, req.id(), req.timeWindow(), bx, by, bw, bh, Color.WHITE);
            hitboxes.add(new BarHitbox(bx, by, bw, bh, step));
        }

        // Section divider label
        double sectionLabelY = optY + OPTIMAL_LANE_HEIGHT + 21;
        gc.setFill(Color.web("#334155"));
        gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, 11.5));
        gc.fillText("All Requests Sorted by Finish Time (f_1 <= f_2 <= ... <= f_n)", 12, sectionLabelY);

        gc.setStroke(COLOR_GRID);
        gc.setLineWidth(1.0);
        gc.strokeLine(12, sectionLabelY + 5, w - RIGHT_PADDING, sectionLabelY + 5);

        // ------------------------------------------------------------------
        // Band 2: Individual Requests Sorted by Finish Time f_i
        // ------------------------------------------------------------------
        double startRowsY = optY + OPTIMAL_LANE_HEIGHT + SECTION_GAP;

        for (int idx = 0; idx < steps.size(); idx++) {
            AlgorithmStep step = steps.get(idx);
            SurgeryRequest req = step.activity();
            double rowY = startRowsY + idx * (ROW_HEIGHT + ROW_GAP);

            boolean isFuture = activeStepIndex >= 0 && idx > activeStepIndex;
            boolean isActive = idx == activeStepIndex;
            boolean isHovered = req.id().equals(hoveredId);

            // Subtle highlight row background for active walkthrough step
            if (isActive) {
                gc.setFill(Color.web("#FFFBEB"));
                gc.fillRoundRect(8, rowY - 2, w - RIGHT_PADDING - 4, ROW_HEIGHT + 4, 5, 5);
            }

            // Left row label: "#i  SRG-xxx"
            gc.save();
            if (isFuture) {
                gc.setGlobalAlpha(0.35);
            }
            gc.setFill(step.selected() ? Color.web("#0F766E") : COLOR_LABEL_TEXT);
            gc.setFont(Font.font("Consolas", step.selected() ? FontWeight.BOLD : FontWeight.NORMAL, 11.5));
            gc.fillText(String.format("#%-2d %s", step.stepNumber(), req.id()), 12, rowY + 17);

            // Draw activity bar
            double bx = mapMinuteToX(req.startMinutes(), axisStartMin, totalMinutes, plotX, plotW);
            double bx2 = mapMinuteToX(req.finishMinutes(), axisStartMin, totalMinutes, plotX, plotW);
            double bw = Math.max(4.0, bx2 - bx);
            double by = rowY + 2;
            double bh = ROW_HEIGHT - 4;

            if (step.selected()) {
                gc.setFill(isHovered ? Color.web("#0F766E") : COLOR_SELECTED_FILL);
                gc.fillRoundRect(bx, by, bw, bh, 5, 5);
                gc.setStroke(isActive ? COLOR_ACTIVE_RING : COLOR_SELECTED_STROKE);
                gc.setLineWidth(isActive ? 2.5 : 1.0);
                gc.strokeRoundRect(bx, by, bw, bh, 5, 5);
                drawBarLabel(gc, req.timeWindow(), req.formattedDuration(), bx, by, bw, bh, Color.WHITE);
            } else {
                gc.setFill(isHovered ? Color.web("#CBD5E1") : COLOR_SKIPPED_FILL);
                gc.fillRoundRect(bx, by, bw, bh, 5, 5);
                // Left rose overlap marker stripe
                gc.setFill(COLOR_SKIPPED_ACCENT);
                gc.fillRoundRect(bx, by, Math.min(4.0, bw), bh, 3, 3);
                gc.setStroke(isActive ? COLOR_ACTIVE_RING : COLOR_SKIPPED_STROKE);
                gc.setLineWidth(isActive ? 2.5 : 1.0);
                gc.strokeRoundRect(bx, by, bw, bh, 5, 5);
                drawBarLabel(gc, req.timeWindow(), "SKIP", bx + 3, by, Math.max(0, bw - 3), bh, Color.web("#334155"));
            }

            gc.restore();
            hitboxes.add(new BarHitbox(bx, by, bw, bh, step));
        }

        // Draw vertical dashed lastFinish guideline during step-by-step walkthrough
        if (activeStepIndex >= 0 && activeStepIndex < steps.size()) {
            AlgorithmStep currentStep = steps.get(activeStepIndex);
            int refFinish = currentStep.lastFinishBefore() != null
                    ? currentStep.lastFinishBefore()
                    : currentStep.lastFinishAfter();
            double lineX = mapMinuteToX(refFinish, axisStartMin, totalMinutes, plotX, plotW);

            gc.save();
            gc.setStroke(COLOR_LAST_FINISH);
            gc.setLineWidth(2.0);
            gc.setLineDashes(6, 4);
            gc.strokeLine(lineX, AXIS_TOP, lineX, h - BOTTOM_PADDING + 4);
            gc.setLineDashes(0);

            String tag = (currentStep.lastFinishBefore() != null ? "lastFinish " : "f_1 ")
                    + TimeUtils.formatMinutes(refFinish);
            double tagW = 96;
            double tagX = Math.min(Math.max(plotX, lineX - tagW / 2.0), w - RIGHT_PADDING - tagW);
            gc.setFill(COLOR_LAST_FINISH);
            gc.fillRoundRect(tagX, 3, tagW, 17, 4, 4);
            gc.setFill(Color.WHITE);
            gc.setFont(Font.font("Consolas", FontWeight.BOLD, 10.5));
            gc.setTextAlign(TextAlignment.CENTER);
            gc.fillText(tag, tagX + tagW / 2.0, 15);
            gc.restore();
        }
    }

    private void drawBarLabel(
            GraphicsContext gc,
            String primary,
            String secondary,
            double x,
            double y,
            double w,
            double h,
            Color textColor
    ) {
        if (w < 38) {
            return;
        }
        gc.save();
        gc.beginPath();
        gc.rect(x + 3, y, Math.max(0, w - 6), h);
        gc.clip();

        gc.setFill(textColor);
        gc.setFont(Font.font("Segoe UI", FontWeight.BOLD, 10.5));
        gc.setTextAlign(TextAlignment.LEFT);

        String label = w > 122 ? primary + " (" + secondary + ")" : primary;
        gc.fillText(label, x + 6, y + h / 2.0 + 4);
        gc.restore();
    }

    private double mapMinuteToX(int minute, int axisStartMin, int totalMinutes, double plotX, double plotW) {
        double ratio = (minute - axisStartMin) / (double) totalMinutes;
        return plotX + ratio * plotW;
    }

    private void handleMouseMoved(MouseEvent event) {
        BarHitbox hit = findHitbox(event.getX(), event.getY());
        if (hit == null) {
            if (hoveredId != null) {
                hoveredId = null;
                Tooltip.uninstall(canvas, hoverTooltip);
                redraw();
            }
            return;
        }

        String id = hit.step.activity().id();
        if (!id.equals(hoveredId)) {
            hoveredId = id;
            SurgeryRequest req = hit.step.activity();
            hoverTooltip.setText(String.format(
                    "%s — %s%nPrep Start (s_%d): %s  |  Finish + Sanitization (f_%d): %s  (%s)%nDecision: %s — %s",
                    req.id(),
                    req.description(),
                    hit.step.stepNumber(),
                    req.formattedStart(),
                    hit.step.stepNumber(),
                    req.formattedFinish(),
                    req.formattedDuration(),
                    hit.step.decisionLabel(),
                    hit.step.explanation()
            ));
            Tooltip.install(canvas, hoverTooltip);
            redraw();
        }
    }

    private void handleMouseClicked(MouseEvent event) {
        BarHitbox hit = findHitbox(event.getX(), event.getY());
        if (hit != null && onBarClicked != null) {
            onBarClicked.accept(hit.step.activity());
        }
    }

    private BarHitbox findHitbox(double mx, double my) {
        for (int i = hitboxes.size() - 1; i >= 0; i--) {
            BarHitbox box = hitboxes.get(i);
            if (mx >= box.x && mx <= box.x + box.w && my >= box.y && my <= box.y + box.h) {
                return box;
            }
        }
        return null;
    }

    private record BarHitbox(double x, double y, double w, double h, AlgorithmStep step) {
    }
}
