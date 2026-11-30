package org.example.model;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Complete output of running the Greedy Activity Selection algorithm on a set of
 * robotic surgery requests, including the optimal daily schedule, skipped overlapping
 * requests, step-by-step trace, and complexity telemetry.
 */
public final class ScheduleResult {

    private final int inputCount;
    private final List<SurgeryRequest> sortedActivities;
    private final List<SurgeryRequest> selectedActivities;
    private final List<SurgeryRequest> skippedActivities;
    private final List<AlgorithmStep> steps;
    private final boolean alreadySorted;
    private final int sortComparisons;
    private final long executionTimeNanos;

    private final Set<String> selectedIds;
    private final Map<String, AlgorithmStep> stepById;

    public ScheduleResult(
            int inputCount,
            List<SurgeryRequest> sortedActivities,
            List<SurgeryRequest> selectedActivities,
            List<SurgeryRequest> skippedActivities,
            List<AlgorithmStep> steps,
            boolean alreadySorted,
            int sortComparisons,
            long executionTimeNanos
    ) {
        this.inputCount = inputCount;
        this.sortedActivities = List.copyOf(sortedActivities);
        this.selectedActivities = List.copyOf(selectedActivities);
        this.skippedActivities = List.copyOf(skippedActivities);
        this.steps = List.copyOf(steps);
        this.alreadySorted = alreadySorted;
        this.sortComparisons = sortComparisons;
        this.executionTimeNanos = executionTimeNanos;

        Set<String> ids = new HashSet<>();
        for (SurgeryRequest req : selectedActivities) {
            ids.add(req.id());
        }
        this.selectedIds = Collections.unmodifiableSet(ids);

        Map<String, AlgorithmStep> byId = new HashMap<>();
        for (AlgorithmStep step : steps) {
            byId.put(step.activity().id(), step);
        }
        this.stepById = Collections.unmodifiableMap(byId);
    }

    public static ScheduleResult empty(long executionTimeNanos) {
        return new ScheduleResult(
                0,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                true,
                0,
                executionTimeNanos
        );
    }

    public int inputCount() {
        return inputCount;
    }

    public List<SurgeryRequest> sortedActivities() {
        return sortedActivities;
    }

    public List<SurgeryRequest> selectedActivities() {
        return selectedActivities;
    }

    public List<SurgeryRequest> skippedActivities() {
        return skippedActivities;
    }

    public List<AlgorithmStep> steps() {
        return steps;
    }

    public boolean alreadySorted() {
        return alreadySorted;
    }

    public int sortComparisons() {
        return sortComparisons;
    }

    public long executionTimeNanos() {
        return executionTimeNanos;
    }

    public int scheduledCount() {
        return selectedActivities.size();
    }

    public int skippedCount() {
        return skippedActivities.size();
    }

    public double fulfillmentRatePercent() {
        if (inputCount == 0) {
            return 0.0;
        }
        return (scheduledCount() * 100.0) / inputCount;
    }

    public int totalBusyMinutes() {
        int sum = 0;
        for (SurgeryRequest req : selectedActivities) {
            sum += req.durationMinutes();
        }
        return sum;
    }

    public int scheduleSpanMinutes() {
        if (selectedActivities.isEmpty()) {
            return 0;
        }
        int earliest = selectedActivities.getFirst().startMinutes();
        int latest = selectedActivities.getLast().finishMinutes();
        return Math.max(0, latest - earliest);
    }

    public int totalIdleGapMinutes() {
        return Math.max(0, scheduleSpanMinutes() - totalBusyMinutes());
    }

    public double utilizationWithinSpanPercent() {
        int span = scheduleSpanMinutes();
        if (span == 0) {
            return 0.0;
        }
        return (totalBusyMinutes() * 100.0) / span;
    }

    public boolean isSelected(String surgeryId) {
        return selectedIds.contains(surgeryId);
    }

    public Optional<AlgorithmStep> stepForId(String surgeryId) {
        return Optional.ofNullable(stepById.get(surgeryId));
    }

    public String observedComplexitySummary() {
        if (inputCount <= 1 || alreadySorted) {
            return "O(n) (input already sorted by f_i)";
        }
        return "O(n log n) (Merge Sort + O(n) greedy scan)";
    }
}
