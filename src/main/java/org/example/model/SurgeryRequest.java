package org.example.model;

import org.example.util.TimeUtils;

/**
 * Represents a non-emergency robotic surgery request submitted for the single
 * robotic surgery operating room.
 *
 * <ul>
 *     <li>{@code id} — Unique surgery request identifier (e.g., {@code SRG-101})</li>
 *     <li>{@code description} — Procedure & department description</li>
 *     <li>{@code startMinutes} ({@code s_i}) — Preparation start time (minutes from 00:00)</li>
 *     <li>{@code finishMinutes} ({@code f_i}) — Surgery completion + room sanitization time (minutes from 00:00)</li>
 * </ul>
 */
public record SurgeryRequest(
        String id,
        String description,
        int startMinutes,
        int finishMinutes
) {

    public SurgeryRequest {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Surgery request ID cannot be empty.");
        }
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("Surgery description cannot be empty.");
        }
        id = id.trim();
        description = description.trim();

        if (startMinutes < TimeUtils.MIN_MINUTES || startMinutes >= TimeUtils.MAX_MINUTES) {
            throw new IllegalArgumentException(
                    "Preparation start time (s_i) must be between 00:00 and 23:59.");
        }
        if (finishMinutes <= TimeUtils.MIN_MINUTES || finishMinutes > TimeUtils.MAX_MINUTES) {
            throw new IllegalArgumentException(
                    "Completion + sanitization time (f_i) must be between 00:01 and 24:00.");
        }
        if (startMinutes >= finishMinutes) {
            throw new IllegalArgumentException(
                    "Completion + sanitization time (f_i = " + TimeUtils.formatMinutes(finishMinutes)
                            + ") must be strictly after preparation start time (s_i = "
                            + TimeUtils.formatMinutes(startMinutes) + ").");
        }
    }

    public static SurgeryRequest of(String id, String description, String startTime, String finishTime) {
        return new SurgeryRequest(
                id,
                description,
                TimeUtils.parseTimeToMinutes(startTime),
                TimeUtils.parseTimeToMinutes(finishTime)
        );
    }

    public int durationMinutes() {
        return finishMinutes - startMinutes;
    }

    public String formattedStart() {
        return TimeUtils.formatMinutes(startMinutes);
    }

    public String formattedFinish() {
        return TimeUtils.formatMinutes(finishMinutes);
    }

    public String formattedDuration() {
        return TimeUtils.formatDuration(durationMinutes());
    }

    public String timeWindow() {
        return formattedStart() + " - " + formattedFinish();
    }
}
