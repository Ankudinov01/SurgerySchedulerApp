package org.example.util;

/**
 * Utility methods for parsing and formatting daily operating room timestamps
 * represented as integer minutes from midnight (00:00 = 0 .. 24:00 = 1440).
 */
public final class TimeUtils {

    public static final int MIN_MINUTES = 0;
    public static final int MAX_MINUTES = 24 * 60; // 1440 (24:00)

    private TimeUtils() {
    }

    /**
     * Parses a 24-hour timestamp in {@code H:mm} or {@code HH:mm} format
     * (from {@code 00:00} to {@code 24:00}) into minutes since midnight.
     */
    public static int parseTimeToMinutes(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("Time cannot be empty. Use HH:mm format (e.g. 08:30).");
        }
        String trimmed = raw.trim();
        String[] parts = trimmed.split(":");
        if (parts.length != 2 || parts[0].isEmpty() || parts[1].length() != 2) {
            throw new IllegalArgumentException(
                    "Invalid time \"" + trimmed + "\". Expected HH:mm format (e.g. 08:30).");
        }

        int hours;
        int minutes;
        try {
            hours = Integer.parseInt(parts[0]);
            minutes = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                    "Invalid time \"" + trimmed + "\". Hours and minutes must be numeric.");
        }

        if (hours < 0 || hours > 24 || minutes < 0 || minutes >= 60 || (hours == 24 && minutes > 0)) {
            throw new IllegalArgumentException(
                    "Time \"" + trimmed + "\" is out of range. Valid range is 00:00 to 24:00.");
        }

        return hours * 60 + minutes;
    }

    /**
     * Formats minutes since midnight into {@code HH:mm}.
     */
    public static String formatMinutes(int totalMinutes) {
        if (totalMinutes < MIN_MINUTES || totalMinutes > MAX_MINUTES) {
            throw new IllegalArgumentException("Minutes out of range [0..1440]: " + totalMinutes);
        }
        int hours = totalMinutes / 60;
        int minutes = totalMinutes % 60;
        return String.format("%02d:%02d", hours, minutes);
    }

    /**
     * Formats a non-negative duration in minutes as a human-readable string (e.g. "2h 15m" or "45m").
     */
    public static String formatDuration(int durationMinutes) {
        if (durationMinutes < 0) {
            throw new IllegalArgumentException("Duration cannot be negative: " + durationMinutes);
        }
        int hours = durationMinutes / 60;
        int minutes = durationMinutes % 60;
        if (hours == 0) {
            return minutes + "m";
        }
        if (minutes == 0) {
            return hours + "h";
        }
        return String.format("%dh %02dm", hours, minutes);
    }
}
