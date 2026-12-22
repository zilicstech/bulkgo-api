package com.bulkorder.api.tenancy;

import java.security.SecureRandom;
import java.util.function.Predicate;

/**
 * The account id shown and stored for a marketplace account. Six letters or
 * digits, and the value the rest of the tenant app uses to point at the account.
 */
public final class AccountCodes {
    private static final SecureRandom RANDOM = new SecureRandom();

    private AccountCodes() {
    }

    public static String next(Predicate<String> taken) {
        for (int attempt = 0; attempt < 32; attempt++) {
            String code = TenantIds.next(RANDOM);
            if (!taken.test(code)) {
                return code;
            }
        }
        throw new IllegalStateException("Could not assign an account id.");
    }
}
