package org.example.algorithm;

import org.example.model.AlgorithmStep;
import org.example.model.ScheduleResult;
import org.example.model.SurgeryRequest;
import org.example.util.TimeUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Greedy Activity Selection solver for the Robotic Surgery Operating Room problem.
 *
 * <p>Implements the exact Greedy Algorithm exploiting:
 * <ol>
 *     <li><b>Optimal Substructure:</b> Including activity {@code a_k} leaves optimal subproblems
 *         of compatible activities before and after {@code a_k}.</li>
 *     <li><b>Greedy Choice Property:</b> Repeatedly picking the compatible activity with the
 *         earliest finish time {@code f_i} leaves the maximum remaining room time for subsequent surgeries.</li>
 * </ol>
 *
 * <p><b>Complexity:</b>
 * <ul>
 *     <li>Time: {@code O(n log n)} using stable Merge Sort + {@code O(n)} linear scan
 *         (or {@code O(n)} when input is already sorted by {@code f_i}).</li>
 *     <li>Auxiliary Space (scan): {@code O(1)} tracking {@code lastFinish} (excluding output list and Merge Sort buffer).</li>
 * </ul>
 */
public final class ActivitySelectionSolver {

    /**
     * Computes a maximum-cardinality set of mutually compatible surgeries for the single
     * robotic surgery operating room.
     *
     * <p>Pseudocode implemented directly:
     * <pre>{@code
     * if A is empty then
     *     return empty list
     *
     * sort A by finish time f in non-decreasing order
     *
     * S <- [ A[1] ]
     * last_Selected_Index <- 1
     * lastFinish <- A[1].f
     *
     * for i <- 2 to n do
     *     if A[i].s >= lastFinish then
     *         append A[i] to S
     *         lastFinish <- A[i].f
     * return S
     * }</pre>
     */
    public ScheduleResult solve(List<SurgeryRequest> requests) {
        long startNanos = System.nanoTime();

        // if A is empty then return empty list
        if (requests == null || requests.isEmpty()) {
            return ScheduleResult.empty(System.nanoTime() - startNanos);
        }

        int n = requests.size();
        SurgeryRequest[] sorted = requests.toArray(new SurgeryRequest[0]);

        // Check in O(n) whether input is already sorted in monotonically increasing order of f_i
        boolean alreadySorted = isSortedByFinishTime(sorted);
        int sortComparisons = 0;

        if (!alreadySorted) {
            // Step 1: Sort all n activities so that f_1 <= f_2 <= ... <= f_n using Merge Sort O(n log n)
            SurgeryRequest[] buffer = new SurgeryRequest[n];
            sortComparisons = mergeSortByFinishTime(sorted, buffer, 0, n - 1);
        }

        List<SurgeryRequest> selected = new ArrayList<>();
        List<SurgeryRequest> skipped = new ArrayList<>();
        List<AlgorithmStep> steps = new ArrayList<>(n);

        // Step 2: Select the first activity a_1 (earliest finish time overall)
        SurgeryRequest first = sorted[0];
        selected.add(first);
        int lastFinish = first.finishMinutes();
        String lastSelectedId = first.id();

        steps.add(new AlgorithmStep(
                1,
                first,
                null,
                true,
                lastFinish,
                null,
                "First activity (earliest f_1 = " + first.formattedFinish() + ")",
                "Selected a_1: finishes earliest overall (" + first.formattedFinish()
                        + "), maximizing remaining operating room time."
        ));

        // Step 3: Iterate through remaining sorted activities from i = 2 to n (0-based 1..n-1)
        for (int i = 1; i < n; i++) {
            SurgeryRequest current = sorted[i];
            int previousFinish = lastFinish;

            if (current.startMinutes() >= lastFinish) {
                selected.add(current);
                lastFinish = current.finishMinutes();
                String prevId = lastSelectedId;
                lastSelectedId = current.id();

                String condition = current.formattedStart() + " >= " + TimeUtils.formatMinutes(previousFinish);
                String explanation = "Compatible after " + prevId
                        + " (sanitized by " + TimeUtils.formatMinutes(previousFinish)
                        + "). Selected and updated lastFinish to " + current.formattedFinish() + ".";

                steps.add(new AlgorithmStep(
                        i + 1,
                        current,
                        previousFinish,
                        true,
                        lastFinish,
                        null,
                        condition,
                        explanation
                ));
            } else {
                skipped.add(current);

                String condition = current.formattedStart() + " < " + TimeUtils.formatMinutes(previousFinish);
                String explanation = "Overlaps with " + lastSelectedId
                        + " (room busy until " + TimeUtils.formatMinutes(previousFinish)
                        + "). Skipped.";

                steps.add(new AlgorithmStep(
                        i + 1,
                        current,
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
                List.of(sorted),
                selected,
                skipped,
                steps,
                alreadySorted,
                sortComparisons,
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
     * Stable top-down Merge Sort ordering activities in monotonically non-decreasing order
     * of finish time {@code f_i} in guaranteed {@code O(n log n)} time.
     *
     * @return number of key comparisons performed
     */
    private int mergeSortByFinishTime(
            SurgeryRequest[] arr,
            SurgeryRequest[] buffer,
            int left,
            int right
    ) {
        if (left >= right) {
            return 0;
        }
        int mid = left + (right - left) / 2;
        int comparisons = 0;
        comparisons += mergeSortByFinishTime(arr, buffer, left, mid);
        comparisons += mergeSortByFinishTime(arr, buffer, mid + 1, right);
        comparisons += merge(arr, buffer, left, mid, right);
        return comparisons;
    }

    private int merge(
            SurgeryRequest[] arr,
            SurgeryRequest[] buffer,
            int left,
            int mid,
            int right
    ) {
        System.arraycopy(arr, left, buffer, left, right - left + 1);

        int i = left;
        int j = mid + 1;
        int k = left;
        int comparisons = 0;

        while (i <= mid && j <= right) {
            comparisons++;
            // Use <= to preserve stability when two surgeries share the same finish time f_i
            if (buffer[i].finishMinutes() <= buffer[j].finishMinutes()) {
                arr[k++] = buffer[i++];
            } else {
                arr[k++] = buffer[j++];
            }
        }

        while (i <= mid) {
            arr[k++] = buffer[i++];
        }
        while (j <= right) {
            arr[k++] = buffer[j++];
        }

        return comparisons;
    }
}
