package org.example.model;

import org.example.util.TimeUtils;

/**
 * Captures one iteration (1-based index {@code i}) of the Greedy Activity Selection algorithm
 * after sorting all surgery requests by finish time {@code f_1 <= f_2 <= ... <= f_n}.
 */
public record AlgorithmStep(
        int stepNumber,
        SurgeryRequest activity,
        Integer lastFinishBefore,
        boolean selected,
        int lastFinishAfter,
        String conflictWithId,
        String conditionText,
        String explanation
) {

    public String formattedLastFinishBefore() {
        return lastFinishBefore == null ? "—" : TimeUtils.formatMinutes(lastFinishBefore);
    }

    public String formattedLastFinishAfter() {
        return TimeUtils.formatMinutes(lastFinishAfter);
    }

    public String decisionLabel() {
        return selected ? "SELECT" : "SKIP";
    }
}
