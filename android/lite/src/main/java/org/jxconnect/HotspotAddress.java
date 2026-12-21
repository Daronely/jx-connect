package org.jxconnect;

/** Validate a literal local address before binding either listener or issuing its certificate. */
final class HotspotAddress {
    static String parse(String raw) {
        String[] parts = raw.trim().split("[.]", -1);
        if (parts.length != 4) return null;
        int[] digits = new int[4];
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].isEmpty() || parts[i].length() > 3) return null;
            for (char c : parts[i].toCharArray()) {
                int digit = Character.digit(c, 10);
                if (digit < 0) return null;
                digits[i] = digits[i] * 10 + digit;
            }
            if (digits[i] > 255) return null;
        }
        boolean local = digits[0] == 10 || (digits[0] == 192 && digits[1] == 168)
            || (digits[0] == 172 && digits[1] >= 16 && digits[1] <= 31);
        if (!local) return null;
        return digits[0] + "." + digits[1] + "." + digits[2] + "." + digits[3];
    }
}
