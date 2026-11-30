package org.example.persistence;

import org.example.algorithm.ActivitySelectionSolver;
import org.example.model.ScheduleResult;
import org.example.model.SurgeryRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SurgeryFileRepositoryTest {

    private final SurgeryFileRepository repository = new SurgeryFileRepository();

    @Test
    void csvRoundTripPreservesQuotesCommasAndUnicode(@TempDir Path tempDir) throws IOException {
        Path csv = tempDir.resolve("nested/room_requests.csv");
        List<SurgeryRequest> original = List.of(
                SurgeryRequest.of("SRG-01", "Urology, \"da Vinci\" Prostatectomy", "07:30", "09:15"),
                SurgeryRequest.of("SRG-02", "Кардіологія: Роботизована пластика клапана", "09:15", "11:45"),
                SurgeryRequest.of("SRG-03", "Late-Evening Robotic Hernia Repair", "21:30", "24:00")
        );

        repository.saveToCsv(csv, original);
        assertTrue(Files.exists(csv));

        List<SurgeryRequest> reloaded = repository.loadFromCsv(csv);
        assertEquals(original, reloaded);
    }

    @Test
    void rejectsMalformedOrDuplicateRowsWithLineNumbers(@TempDir Path tempDir) throws IOException {
        Path duplicateFile = tempDir.resolve("dup.csv");
        Files.writeString(duplicateFile, """
                id,description,start_time,finish_time
                SRG-01,Case A,08:00,09:30
                SRG-01,Case B,10:00,11:30
                """, StandardCharsets.UTF_8);

        IllegalArgumentException dupEx = assertThrows(
                IllegalArgumentException.class,
                () -> repository.loadFromCsv(duplicateFile)
        );
        assertTrue(dupEx.getMessage().contains("Line 3"));

        Path invalidTimeFile = tempDir.resolve("bad_time.csv");
        Files.writeString(invalidTimeFile, """
                id,description,start_time,finish_time
                SRG-01,Invalid window,12:00,11:00
                """, StandardCharsets.UTF_8);

        IllegalArgumentException timeEx = assertThrows(
                IllegalArgumentException.class,
                () -> repository.loadFromCsv(invalidTimeFile)
        );
        assertTrue(timeEx.getMessage().contains("Line 2"));
    }

    @Test
    void exportsScheduleReportsInTextAndCsvFormats(@TempDir Path tempDir) throws IOException {
        ActivitySelectionSolver solver = new ActivitySelectionSolver();
        ScheduleResult result = solver.solve(SurgeryFileRepository.createSampleMorningRequests());

        Path txtReport = tempDir.resolve("schedule.txt");
        repository.exportScheduleReport(txtReport, result);
        String txtContent = Files.readString(txtReport, StandardCharsets.UTF_8);
        assertTrue(txtContent.contains("ROBOTIC SURGERY OPERATING ROOM"));
        assertTrue(txtContent.contains("SRG-102"));
        assertTrue(txtContent.contains("Max surgeries scheduled (|S|)    : 6"));

        Path csvReport = tempDir.resolve("schedule_trace.csv");
        repository.exportScheduleReport(csvReport, result);
        List<String> lines = Files.readAllLines(csvReport, StandardCharsets.UTF_8);
        assertEquals(13, lines.size()); // header + 12 sorted steps
        assertTrue(lines.getFirst().startsWith("step,id,description"));
    }
}
