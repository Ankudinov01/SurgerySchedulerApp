package org.example.algorithm;

import org.example.model.AlgorithmStep;
import org.example.model.ScheduleResult;
import org.example.model.SurgeryRequest;
import org.example.util.TimeUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Improved Greedy Activity Selection solver for the Robotic Surgery Operating Room problem
 * using a Stable Counting Sort over the bounded daily finish-time range {@code 1..1440}.
 *
 * <p><b>Complexity:</b>
 * <ul>
 *     <li>Time: {@code O(n + k)} with {@code k = 1440} (linear {@code O(n)}),
 *         or a single {@code O(n)} pass when input is already sorted by finish time {@code f_i}.</li>
 *     <li>Space: {@code O(n + k)} for Stable Counting Sort output and count arrays ({@code O(1)} auxiliary scan space).</li>
 * </ul>
 */
public final class ActivitySelectionSolver {

    private static final int MAX_FINISH_MINUTE = TimeUtils.MAX_MINUTES; // 1440

    /**
     * Computes a maximum-cardinality set of mutually compatible surgeries for the single
     * robotic surgery operating room.
     *
     * <p>Pseudocode implemented directly:
     * <pre>{@code
     * IMPROVED_GREEDY(requests):
     *     if requests is empty:
     *         return []
     *
     *     ordered <- copy of requests
     *
     *     if ordered is not sorted by finish time:
     *         ordered <- STABLE_COUNTING_SORT(ordered, range 1..1440)
     *
     *     selected <- []
     *     lastFinish <- 0
     *
     *     for request in ordered:
     *         if request.start >= lastFinish:
     *             append request to selected
     *             lastFinish <- request.finish
     *     return selected
     * }</pre>
     */
    public ScheduleResult solve(List<SurgeryRequest> requests) {
        long startNanos = System.nanoTime();

        // if requests is empty: return []
        if (requests == null || requests.isEmpty()) {
            return ScheduleResult.empty(System.nanoTime() - startNanos);
        }

        int n = requests.size();

        // ordered <- copy of requests
        SurgeryRequest[] ordered = requests.toArray(new SurgeryRequest[0]);

        // if ordered is not sorted by finish time:
        //     ordered <- STABLE_COUNTING_SORT(ordered, range 1..1440)
        boolean alreadySorted = isSortedByFinishTime(ordered);
        if (!alreadySorted) {
            ordered = stableCountingSortByFinishTime(ordered);
        }

        // selected <- []
        // lastFinish <- 0
        List<SurgeryRequest> selected = new ArrayList<>();
        List<SurgeryRequest> skipped = new ArrayList<>();
        List<AlgorithmStep> steps = new ArrayList<>(n);

        int lastFinish = 0;
        String lastSelectedId = null;

        // for request in ordered:
        for (int i = 0; i < n; i++) {
            SurgeryRequest request = ordered[i];
            int previousFinish = lastFinish;

            // if request.start >= lastFinish:
            if (request.startMinutes() >= lastFinish) {
                selected.add(request);
                lastFinish = request.finishMinutes();

                String condition;
                String explanation;
                if (lastSelectedId == null) {
                    condition = request.formattedStart() + " >= 00:00 (earliest f_1 = " + request.formattedFinish() + ")";
                    explanation = "Selected first activity: finishes earliest overall (" + request.formattedFinish()
                            + "), maximizing remaining operating room time.";
                } else {
                    condition = request.formattedStart() + " >= " + TimeUtils.formatMinutes(previousFinish);
                    explanation = "Compatible after " + lastSelectedId
                            + " (sanitized by " + TimeUtils.formatMinutes(previousFinish)
                            + "). Selected and updated lastFinish to " + request.formattedFinish() + ".";
                }

                lastSelectedId = request.id();

                steps.add(new AlgorithmStep(
                        i + 1,
                        request,
                        i == 0 ? null : previousFinish,
                        true,
                        lastFinish,
                        null,
                        condition,
                        explanation
                ));
            } else {
                skipped.add(request);

                String condition = request.formattedStart() + " < " + TimeUtils.formatMinutes(previousFinish);
                String explanation = "Overlaps with " + lastSelectedId
                        + " (room busy until " + TimeUtils.formatMinutes(previousFinish)
                        + "). Skipped.";

                steps.add(new AlgorithmStep(
                        i + 1,
                        request,
                        previousFinish,
                        false,
                        previousFinish,
                        lastSelectedId,
                        condition,
                        explanation
                ));
            }
        }

        long elapsedNanos = System.nanoTime() - startNanos;
        return new ScheduleResult(
                n,
                List.of(ordered),
                selected,
                skipped,
                steps,
                alreadySorted,
                elapsedNanos
        );
    }

    /**
     * Verifies in {@code O(n)} time whether {@code f_1 <= f_2 <= ... <= f_n}.
     */
    public boolean isSortedByFinishTime(SurgeryRequest[] array) {
        for (int i = 1; i < array.length; i++) {
            if (array[i - 1].finishMinutes() > array[i].finishMinutes()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Stable Counting Sort ordering requests by finish time {@code f_i} in range {@code 1..1440}
     * in {@code O(n + k)} time ({@code k = 1440}).
     */
    private SurgeryRequest[] stableCountingSortByFinishTime(SurgeryRequest[] input) {
        int[] count = new int[MAX_FINISH_MINUTE + 1];

        for (SurgeryRequest request : input) {
            count[request.finishMinutes()]++;
        }

        for (int minute = 1; minute <= MAX_FINISH_MINUTE; minute++) {
            count[minute] += count[minute - 1];
        }

        SurgeryRequest[] output = new SurgeryRequest[input.length];
        for (int i = input.length - 1; i >= 0; i--) {
            SurgeryRequest request = input[i];
            int position = --count[request.finishMinutes()];
            output[position] = request;
        }

        return output;
    }
}
