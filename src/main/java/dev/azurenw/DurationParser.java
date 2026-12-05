package dev.azurenw;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses durations like "30m", "12h", "7d", "2w", "1mo", "1d12h" and formats milliseconds. */
public final class DurationParser {

    private static final Pattern TOKEN = Pattern.compile("(\\d+)(mo|s|m|h|d|w|y)");
    private static final long MAX_MILLIS = 3650L * 24L * 60L * 60L * 1000L; // 10 years

    private DurationParser() {
    }

    /** @return duration in milliseconds, or null if the input is invalid, zero or too large. */
    public static Long parse(String input) {
        if (input == null) {
            return null;
        }
        String s = input.trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty()) {
            return null;
        }
        long total = 0L;
        int pos = 0;
        try {
            while (pos < s.length()) {
                Matcher m = TOKEN.matcher(s);
                m.region(pos, s.length());
                if (!m.lookingAt()) {
                    return null;
                }
                String digits = m.group(1);
                if (digits.length() > 9) {
                    return null;
                }
                long amount = Long.parseLong(digits);
                total = Math.addExact(total, Math.multiplyExact(amount, unitMillis(m.group(2))));
                if (total > MAX_MILLIS) {
                    return null;
                }
                pos = m.end();
            }
        } catch (ArithmeticException | NumberFormatException ex) {
            return null;
        }
        return total > 0L ? total : null;
    }

    private static long unitMillis(String unit) {
        return switch (unit) {
            case "s" -> 1_000L;
            case "m" -> 60_000L;
            case "h" -> 3_600_000L;
            case "d" -> 86_400_000L;
            case "w" -> 604_800_000L;
            case "mo" -> 2_592_000_000L; // 30 days
            case "y" -> 31_536_000_000L; // 365 days
            default -> throw new IllegalArgumentException("Unknown unit: " + unit);
        };
    }

    /** Formats milliseconds like "6d 22h 48m". Rounds up to whole seconds. */
    public static String format(long millis) {
        long totalSeconds = (Math.max(0L, millis) + 999L) / 1000L;
        if (totalSeconds <= 0L) {
            return "0s";
        }
        long days = totalSeconds / 86_400L;
        long hours = (totalSeconds % 86_400L) / 3_600L;
        long minutes = (totalSeconds % 3_600L) / 60L;
        long seconds = totalSeconds % 60L;

        StringBuilder sb = new StringBuilder();
        if (days > 0) {
            sb.append(days).append("d ");
        }
        if (hours > 0) {
            sb.append(hours).append("h ");
        }
        if (minutes > 0) {
            sb.append(minutes).append("m ");
        }
        if (days == 0 && hours == 0 && seconds > 0) {
            sb.append(seconds).append("s ");
        }
        return sb.toString().trim();
    }
      }
