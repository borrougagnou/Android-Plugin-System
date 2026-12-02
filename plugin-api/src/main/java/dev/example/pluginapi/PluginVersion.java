package dev.example.pluginapi;

import java.math.BigInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Compares SemVer 2.0.0 versions. Build metadata never changes precedence. */
public final class PluginVersion {
    private static final Pattern VERSION = Pattern.compile(
        "^(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)" +
        "(?:-([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?" +
        "(?:\\+([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?$"
    );

    private PluginVersion() {}

    /** Negative for older, zero for equal precedence, positive for newer. */
    public static int compare(String candidate, String installed) {
        String[] a = parse(candidate);
        String[] b = parse(installed);
        for (int i = 0; i < 3; i++) {
            int difference = new BigInteger(a[i]).compareTo(new BigInteger(b[i]));
            if (difference != 0) return difference;
        }
        if (a[3] == null) return b[3] == null ? 0 : 1;
        if (b[3] == null) return -1;

        String[] left = a[3].split("\\.");
        String[] right = b[3].split("\\.");
        for (int i = 0; i < Math.min(left.length, right.length); i++) {
            boolean an = isDigits(left[i]);
            boolean bn = isDigits(right[i]);
            int difference;
            if (an && bn) difference = new BigInteger(left[i]).compareTo(new BigInteger(right[i]));
            else if (an) difference = -1;
            else if (bn) difference = 1;
            else difference = left[i].compareTo(right[i]);
            if (difference != 0) return difference;
        }
        return Integer.compare(left.length, right.length);
    }

    public static void validate(String version) { parse(version); }

    private static String[] parse(String version) {
        if (version == null) throw new IllegalArgumentException("Missing plugin version");
        Matcher match = VERSION.matcher(version);
        if (!match.matches()) throw new IllegalArgumentException("Invalid semantic version: " + version);
        String prerelease = match.group(4);
        if (prerelease != null) {
            for (String identifier : prerelease.split("\\.")) {
                if (isDigits(identifier) && identifier.length() > 1 && identifier.startsWith("0")) {
                    throw new IllegalArgumentException("Invalid numeric prerelease identifier: " + version);
                }
            }
        }
        return new String[]{match.group(1), match.group(2), match.group(3), prerelease};
    }

    private static boolean isDigits(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) < '0' || s.charAt(i) > '9') return false;
        }
        return !s.isEmpty();
    }
}
