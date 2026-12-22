package com.bulkorder.api.tenancy;

import java.security.SecureRandom;
import java.util.regex.Pattern;

/**
 * A tenant id is six characters and is also the Postgres schema name.
 * The first character is a letter so the value is a valid schema name.
 */
public final class TenantIds {
    public static final Pattern ID = Pattern.compile("[A-Z][A-Z0-9]{5}");
    private static final char[] LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ".toCharArray();
    private static final char[] ALPHANUMERIC = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789".toCharArray();

    private TenantIds() {
    }

    public static String next(SecureRandom random) {
        char[] chars = new char[6];
        chars[0] = LETTERS[random.nextInt(LETTERS.length)];
        for (int i = 1; i < chars.length; i++) {
            chars[i] = ALPHANUMERIC[random.nextInt(ALPHANUMERIC.length)];
        }
        return new String(chars);
    }

    public static String require(String id) {
        if (id == null || !ID.matcher(id).matches()) {
            throw new IllegalArgumentException("Tenant id must be 6 letters or digits and start with a letter.");
        }
        return id;
    }
}
