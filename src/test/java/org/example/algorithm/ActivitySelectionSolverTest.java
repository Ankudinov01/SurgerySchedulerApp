package org.example.algorithm;

import org.example.model.ScheduleResult;
import org.example.model.SurgeryRequest;
import org.example.persistence.SurgeryFileRepository;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ActivitySelectionSolverTest {

    private final ActivitySelectionSolver solver = new ActivitySelectionSolver();

    @Test
    void emptyAndNullInputReturnEmptySchedule() {
        ScheduleResult emptyResult = solver.solve(List.of());
        assertEquals(0, emptyResult.inputCount());
        assertTrue(emptyResult.selectedActivities().isEmpty());
        assertTrue(emptyResult.steps().isEmpty());

        ScheduleResult nullResult = solver.solve(null);
        assertEquals(0, nullResult.inputCount());
        assertTrue(nullResult.selectedActivities().isEmpty());
    }

    @Test
    void singleActivityIsAlwaysSelected() {
        SurgeryRequest only = SurgeryRequest.of("SRG-1", "Urology Procedure", "08:00", "10:00");
        ScheduleResult result = solver.solve(List.of(only));

        assertEquals(1, result.scheduledCount());
        assertEquals(List.of(only), result.selectedActivities());
        assertTrue(result.alreadySorted());
        assertEquals(0, result.sortComparisons());
    }

    @Test
    void touchingSanitizationBoundaryIsCompatible() {
        List<SurgeryRequest> input = List.of(
                SurgeryRequest.of("SRG-2", "Second Back-to-Back", "10:00", "12:00"),
                SurgeryRequest.of("SRG-1", "First Surgery", "08:00", "10:00"),
                SurgeryRequest.of("SRG-3", "Third Back-to-Back", "12:00", "13:30")
        );

        ScheduleResult result = solver.solve(input);
        assertEquals(3, result.scheduledCount());
        assertEquals(List.of("SRG-1", "SRG-2", "SRG-3"),
                result.selectedActivities().stream().map(SurgeryRequest::id).toList());
        assertEquals(0, result.totalIdleGapMinutes());
    }

    @Test
    void beatsNaiveEarliestStartAndShortestDurationHeuristics() {
        // Naive earliest-start picks [07:00, 16:00] -> 1 surgery.
        // Naive shortest-duration picks [10:30, 11:15] (45m) -> blocks both [08:00, 11:00] and [11:00, 14:00].
        // Greedy earliest-finish selects [08:00, 11:00] and [11:00, 14:00] -> 2 surgeries!
        List<SurgeryRequest> input = List.of(
                SurgeryRequest.of("LONG", "All-day spine surgery", "07:00", "16:00"),
                SurgeryRequest.of("SHORT-TRAP", "Short overlapping procedure", "10:30", "11:15"),
                SurgeryRequest.of("OPT-2", "Afternoon procedure", "11:00", "14:00"),
                SurgeryRequest.of("OPT-1", "Morning procedure", "08:00", "11:00")
        );

        ScheduleResult result = solver.solve(input);
        assertEquals(2, result.scheduledCount());
        assertEquals(List.of("OPT-1", "OPT-2"),
                result.selectedActivities().stream().map(SurgeryRequest::id).toList());
    }

    @Test
    void detectsPreSortedInputAndRunsInLinearTimePath() {
        List<SurgeryRequest> preSorted = List.of(
                SurgeryRequest.of("A1", "Case 1", "08:00", "09:00"),
                SurgeryRequest.of("A2", "Case 2", "08:30", "10:00"),
                SurgeryRequest.of("A3", "Case 3", "09:00", "11:00"),
                SurgeryRequest.of("A4", "Case 4", "11:00", "12:30")
        );

        ScheduleResult result = solver.solve(preSorted);
        assertTrue(result.alreadySorted());
        assertEquals(0, result.sortComparisons());
        assertEquals(List.of("A1", "A3", "A4"),
                result.selectedActivities().stream().map(SurgeryRequest::id).toList());
    }

    @Test
    void sampleMorningDatasetProducesExpectedOptimalSixSurgeries() {
        List<SurgeryRequest> sample = SurgeryFileRepository.createSampleMorningRequests();
        ScheduleResult result = solver.solve(sample);

        assertFalse(result.alreadySorted());
        assertTrue(result.sortComparisons() > 0);
        assertEquals(12, result.inputCount());
        assertEquals(6, result.scheduledCount());
        assertEquals(6, result.skippedCount());
        assertEquals(12, result.steps().size());
        assertEquals(
                List.of("SRG-102", "SRG-104", "SRG-106", "SRG-108", "SRG-110", "SRG-111"),
                result.selectedActivities().stream().map(SurgeryRequest::id).toList()
        );
        assertValidNonOverlappingSchedule(result.selectedActivities());
    }

    @Test
    void matchesExactDynamicProgrammingOptimalityAcrossRandomSchedules() {
        Random rng = new Random(20261130L);

        for (int trial = 0; trial < 200; trial++) {
            int n = 1 + rng.nextInt(30);
            List<SurgeryRequest> batch = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                int start = rng.nextInt(23 * 60);
                int duration = 15 + rng.nextInt(180);
                int finish = Math.min(24 * 60, start + duration);
                batch.add(new SurgeryRequest("S-" + i, "Random Case " + i, start, finish));
            }

            ScheduleResult greedyResult = solver.solve(batch);
            assertValidNonOverlappingSchedule(greedyResult.selectedActivities());

            int optimalCardinalityByDp = solveMaxCardinalityByDp(batch);
            assertEquals(optimalCardinalityByDp, greedyResult.scheduledCount(),
                    "Greedy cardinality must equal O(n^2) DP optimum on trial " + trial);
        }
    }

    private void assertValidNonOverlappingSchedule(List<SurgeryRequest> schedule) {
        for (int i = 1; i < schedule.size(); i++) {
            SurgeryRequest prev = schedule.get(i - 1);
            SurgeryRequest curr = schedule.get(i);
            assertTrue(curr.startMinutes() >= prev.finishMinutes(),
                    "Overlap detected between " + prev.id() + " and " + curr.id());
        }
    }

    /**
     * Independent O(n^2) Dynamic Programming reference verifier to prove
     * the Greedy algorithm always finds a globally optimal cardinality.
     */
    private int solveMaxCardinalityByDp(List<SurgeryRequest> input) {
        List<SurgeryRequest> sorted = new ArrayList<>(input);
        sorted.sort(Comparator.comparingInt(SurgeryRequest::finishMinutes)
                .thenComparingInt(SurgeryRequest::startMinutes));
        int n = sorted.size();
        int[] dp = new int[n];
        int best = 0;
        for (int i = 0; i < n; i++) {
            dp[i] = 1;
            for (int j = 0; j < i; j++) {
                if (sorted.get(j).finishMinutes() <= sorted.get(i).startMinutes()) {
                    dp[i] = Math.max(dp[i], dp[j] + 1);
                }
            }
            best = Math.max(best, dp[i]);
        }
        return best;
    }
}
