package org.example.persistence;

import org.example.model.AlgorithmStep;
import org.example.model.ScheduleResult;
import org.example.model.SurgeryRequest;
import org.example.util.TimeUtils;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Handles file-based persistence (UTF-8 RFC-4180 CSV) for robotic surgery requests
 * as well as exporting optimal daily room schedules to TXT or CSV reports.
 */
public final class SurgeryFileRepository {

    public static final Path DEFAULT_DATA_FILE = Path.of("data", "surgeries.csv");
    private static final String CSV_HEADER = "id,description,start_time,finish_time";
    private static final DateTimeFormatter REPORT_TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * Loads surgery requests from a UTF-8 CSV file with columns:
     * {@code id,description,start_time,finish_time}.
     */
    public List<SurgeryRequest> loadFromCsv(Path file) throws IOException {
        if (file == null) {
            throw new IllegalArgumentException("File path cannot be null.");
        }
        if (!Files.exists(file)) {
            throw new IOException("Data file does not exist: " + file.toAbsolutePath());
        }

        List<SurgeryRequest> requests = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();

        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line;
            int lineNumber = 0;

            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (lineNumber == 1 && line.startsWith("\uFEFF")) {
                    line = line.substring(1); // Strip UTF-8 BOM if present
                }
                if (line.isBlank()) {
                    continue;
                }

                List<String> columns = parseCsvLine(line, lineNumber);
                if (lineNumber == 1 && isHeaderRow(columns)) {
                    continue;
                }

                if (columns.size() != 4) {
                    throw new IllegalArgumentException(
                            "Line " + lineNumber + ": expected 4 CSV columns (id,description,start_time,finish_time), found "
                                    + columns.size() + ".");
                }

                SurgeryRequest request;
                try {
                    request = SurgeryRequest.of(
                            columns.get(0),
                            columns.get(1),
                            columns.get(2),
                            columns.get(3)
                    );
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("Line " + lineNumber + ": " + e.getMessage(), e);
                }

                String normalizedId = request.id().toUpperCase(Locale.ROOT);
                if (!seenIds.add(normalizedId)) {
                    throw new IllegalArgumentException(
                            "Line " + lineNumber + ": duplicate surgery request ID \"" + request.id() + "\".");
                }

                requests.add(request);
            }
        }

        return requests;
    }

    /**
     * Saves surgery requests to a UTF-8 CSV file, creating parent directories if necessary.
     */
    public void saveToCsv(Path file, List<SurgeryRequest> requests) throws IOException {
        if (file == null) {
            throw new IllegalArgumentException("File path cannot be null.");
        }
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            writer.write(CSV_HEADER);
            writer.newLine();

            for (SurgeryRequest req : requests) {
                writer.write(escapeCsv(req.id()));
                writer.write(',');
                writer.write(escapeCsv(req.description()));
                writer.write(',');
                writer.write(req.formattedStart());
                writer.write(',');
                writer.write(req.formattedFinish());
                writer.newLine();
            }
        }
    }

    /**
     * Exports the optimal schedule result either as a CSV table (if the path ends in {@code .csv})
     * or as a human-readable clinical operations report ({@code .txt}).
     */
    public void exportScheduleReport(Path file, ScheduleResult result) throws IOException {
        if (file == null) {
            throw new IllegalArgumentException("Export file path cannot be null.");
        }
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        String lowerName = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (lowerName.endsWith(".csv")) {
            exportScheduleAsCsv(file, result);
        } else {
            exportScheduleAsText(file, result);
        }
    }

    private void exportScheduleAsCsv(Path file, ScheduleResult result) throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            writer.write("step,id,description,prep_start,finish_sanitization,duration,decision,explanation");
            writer.newLine();
            for (AlgorithmStep step : result.steps()) {
                SurgeryRequest req = step.activity();
                writer.write(String.valueOf(step.stepNumber()));
                writer.write(',');
                writer.write(escapeCsv(req.id()));
                writer.write(',');
                writer.write(escapeCsv(req.description()));
                writer.write(',');
                writer.write(req.formattedStart());
                writer.write(',');
                writer.write(req.formattedFinish());
                writer.write(',');
                writer.write(escapeCsv(req.formattedDuration()));
                writer.write(',');
                writer.write(step.decisionLabel());
                writer.write(',');
                writer.write(escapeCsv(step.explanation()));
                writer.newLine();
            }
        }
    }

    private void exportScheduleAsText(Path file, ScheduleResult result) throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            writer.write("==========================================================================");
            writer.newLine();
            writer.write("  ROBOTIC SURGERY OPERATING ROOM — OPTIMAL DAILY SCHEDULE REPORT");
            writer.newLine();
            writer.write("  Algorithm: Greedy Activity Selection (Earliest Finish Time First)");
            writer.newLine();
            writer.write("  Generated: " + LocalDateTime.now().format(REPORT_TIMESTAMP));
            writer.newLine();
            writer.write("==========================================================================");
            writer.newLine();
            writer.newLine();

            writer.write("SUMMARY METRICS");
            writer.newLine();
            writer.write("--------------------------------------------------------------------------");
            writer.newLine();
            writer.write(String.format("  Total morning requests (n)       : %d%n", result.inputCount()));
            writer.write(String.format("  Max surgeries scheduled (|S|)    : %d (%.1f%% of requests)%n",
                    result.scheduledCount(), result.fulfillmentRatePercent()));
            writer.write(String.format("  Skipped due to room overlap      : %d%n", result.skippedCount()));
            writer.write(String.format("  Total active room time           : %s%n",
                    TimeUtils.formatDuration(result.totalBusyMinutes())));
            writer.write(String.format("  Schedule span & idle gaps        : %s span (%s idle, %.1f%% utilization)%n",
                    TimeUtils.formatDuration(result.scheduleSpanMinutes()),
                    TimeUtils.formatDuration(result.totalIdleGapMinutes()),
                    result.utilizationWithinSpanPercent()));
            writer.write(String.format("  Observed complexity              : %s%n",
                    result.observedComplexitySummary()));
            writer.write(String.format("  Merge Sort comparisons           : %d%n", result.sortComparisons()));
            writer.newLine();

            writer.write("OPTIMAL OPERATING ROOM SCHEDULE (S)");
            writer.newLine();
            writer.write("--------------------------------------------------------------------------");
            writer.newLine();
            if (result.selectedActivities().isEmpty()) {
                writer.write("  (No surgeries scheduled)");
                writer.newLine();
            } else {
                int index = 1;
                int prevFinish = -1;
                for (SurgeryRequest req : result.selectedActivities()) {
                    String gapText = prevFinish < 0
                            ? "First surgery"
                            : "Idle gap: " + TimeUtils.formatDuration(req.startMinutes() - prevFinish);
                    writer.write(String.format("  %2d. [%-7s] %s - %s (%6s) | %s (%s)%n",
                            index++,
                            req.id(),
                            req.formattedStart(),
                            req.formattedFinish(),
                            req.formattedDuration(),
                            req.description(),
                            gapText));
                    prevFinish = req.finishMinutes();
                }
            }
            writer.newLine();

            writer.write("STEP-BY-STEP GREEDY EXECUTION TRACE (SORTED BY FINISH TIME f_i)");
            writer.newLine();
            writer.write("--------------------------------------------------------------------------");
            writer.newLine();
            for (AlgorithmStep step : result.steps()) {
                SurgeryRequest req = step.activity();
                writer.write(String.format("  Step %2d | %-6s | %-7s [%s - %s] | lastFinish=%-5s | %s%n",
                        step.stepNumber(),
                        step.decisionLabel(),
                        req.id(),
                        req.formattedStart(),
                        req.formattedFinish(),
                        step.formattedLastFinishBefore(),
                        step.explanation()));
            }
        }
    }

    /**
     * Returns a realistic morning batch of 12 non-emergency robotic surgery requests
     * illustrating overlaps, back-to-back sanitization boundaries, and why Earliest-Finish
     * outperforms naive Earliest-Start selection.
     */
    public static List<SurgeryRequest> createSampleMorningRequests() {
        return List.of(
                SurgeryRequest.of("SRG-101", "Neurosurgery: Full-Day Robotic Spine Reconstruction", "07:30", "15:30"),
                SurgeryRequest.of("SRG-102", "Urology: Robotic Radical Prostatectomy", "08:00", "09:45"),
                SurgeryRequest.of("SRG-103", "Gynecology: Robotic Myomectomy", "09:15", "11:00"),
                SurgeryRequest.of("SRG-104", "General Surgery: Robotic Cholecystectomy", "09:45", "11:15"),
                SurgeryRequest.of("SRG-105", "Cardiology: Robotic Mitral Valve Repair", "10:30", "13:30"),
                SurgeryRequest.of("SRG-106", "Thoracic: Robotic Lobectomy", "11:30", "13:15"),
                SurgeryRequest.of("SRG-107", "Orthopedics: Robotic Total Knee Arthroplasty", "12:45", "14:30"),
                SurgeryRequest.of("SRG-108", "ENT: Transoral Robotic Oropharyngeal Resection", "13:15", "15:00"),
                SurgeryRequest.of("SRG-109", "Colorectal: Robotic Anterior Resection", "14:30", "17:30"),
                SurgeryRequest.of("SRG-110", "Urology: Robotic Partial Nephrectomy", "15:15", "17:15"),
                SurgeryRequest.of("SRG-111", "General Surgery: Robotic Inguinal Hernia Repair", "17:15", "19:00"),
                SurgeryRequest.of("SRG-112", "Gynecology: Robotic Sacrocolpopexy", "16:45", "19:30")
        );
    }

    private static boolean isHeaderRow(List<String> columns) {
        if (columns.size() < 4) {
            return false;
        }
        String c0 = columns.get(0).trim().toLowerCase(Locale.ROOT);
        String c2 = columns.get(2).trim().toLowerCase(Locale.ROOT);
        return c0.equals("id") && (c2.contains("start") || c2.equals("s") || c2.equals("s_i"));
    }

    private static String escapeCsv(String value) {
        if (value == null) {
            return "";
        }
        boolean needsQuotes = value.indexOf(',') >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0;
        if (!needsQuotes) {
            return value;
        }
        return '"' + value.replace("\"", "\"\"") + '"';
    }

    private static List<String> parseCsvLine(String line, int lineNumber) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        current.append('"');
                        i++; // Escaped quote
                    } else {
                        inQuotes = false;
                    }
                } else {
                    current.append(ch);
                }
            } else {
                if (ch == '"') {
                    if (current.isEmpty()) {
                        inQuotes = true;
                    } else {
                        current.append(ch);
                    }
                } else if (ch == ',') {
                    fields.add(current.toString());
                    current.setLength(0);
                } else {
                    current.append(ch);
                }
            }
        }

        if (inQuotes) {
            throw new IllegalArgumentException(
                    "Line " + lineNumber + ": unterminated quoted value in CSV.");
        }

        fields.add(current.toString());
        return fields;
    }
}
