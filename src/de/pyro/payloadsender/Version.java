package de.pyro.payloadsender;

final class Version {
    private Version() { }

    /** Compares dotted versions by number, so 1.10 is newer than 1.9. */
    static boolean isNewer(String candidate, String current) {
        String[] a = candidate.split("\\."), b = current.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = part(a, i), y = part(b, i);
            if (x != y) return x > y;
        }
        return false;
    }

    private static int part(String[] p, int i) {
        if (i >= p.length) return 0;
        String digits = p[i].replaceFirst("[^0-9].*$", "");
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
