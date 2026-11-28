package com.vesta.ai;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure parsing helpers. No car writes; accepts only Mode 01, PIDs 0C and 05. */
public final class ElmProtocol {
    private ElmProtocol() {}
    public static Double parse(String raw, int pid) {
        if (raw == null) return null;
        String upper = raw.toUpperCase(Locale.US);
        if (upper.contains("NO DATA") || upper.contains("UNABLE TO CONNECT") || upper.contains("STOPPED") || upper.contains("ERROR")) return null;
        // Matches 41 0C 1A F8, 410C1AF8, and 7E8 04 41 0C 1A F8.
        Matcher m = Pattern.compile("(?<![0-9A-F])41\\s*0" + (pid == 0x0C ? "C" : "5") + "\\s*([0-9A-F]{2})" + (pid == 0x0C ? "\\s*([0-9A-F]{2})" : "") + "(?![0-9A-F])").matcher(upper);
        if (!m.find()) return null;
        int a = Integer.parseInt(m.group(1), 16);
        if (pid == 0x0C) {
            int b = Integer.parseInt(m.group(2), 16);
            double rpm = (256 * a + b) / 4.0;
            return rpm <= 16383.75 ? rpm : null;
        }
        int temp = a - 40;
        return (temp >= -40 && temp <= 215) ? (double)temp : null;
    }
}
