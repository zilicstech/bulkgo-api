package com.bulkorder.api.store;

import com.bulkorder.api.domain.FlipkartOrderRunEntity;
import com.bulkorder.api.domain.MarketplaceAccountEntity;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Pairs a new Flipkart order with the active accounts used least often since
 * midnight in India. A tie goes to the account that was used longer ago, then
 * to email order, so the same accounts are not chosen again while others are free.
 */
public final class AccountRotation {
    public static final ZoneId DAY = ZoneId.of("Asia/Kolkata");

    private AccountRotation() {
    }

    public record Use(long count, Instant last) {
    }

    public static Instant startOfToday(Instant now) {
        return now.atZone(DAY).toLocalDate().atStartOfDay(DAY).toInstant();
    }

    public static Map<UUID, Use> tally(List<FlipkartOrderRunEntity> runs, Instant start) {
        Map<UUID, Use> uses = new HashMap<>();
        for (FlipkartOrderRunEntity run : runs) {
            if (run.getAccountId() == null || run.getCreatedAt() == null || run.getCreatedAt().isBefore(start)) {
                continue;
            }
            uses.merge(run.getAccountId(), new Use(1, run.getCreatedAt()), AccountRotation::combine);
        }
        return uses;
    }

    public static List<MarketplaceAccountEntity> pick(List<MarketplaceAccountEntity> active, Map<UUID, Use> uses, int count) {
        return active.stream()
                .sorted(Comparator
                        .comparingLong((MarketplaceAccountEntity account) -> countOf(uses, account.getId()))
                        .thenComparing(account -> lastOf(uses, account.getId()), Comparator.nullsFirst(Comparator.naturalOrder()))
                        .thenComparing(AccountRotation::email))
                .limit(count)
                .toList();
    }

    private static Use combine(Use left, Use right) {
        Instant last = left.last().isAfter(right.last()) ? left.last() : right.last();
        return new Use(left.count() + right.count(), last);
    }

    private static long countOf(Map<UUID, Use> uses, UUID accountId) {
        Use use = uses.get(accountId);
        return use == null ? 0 : use.count();
    }

    private static Instant lastOf(Map<UUID, Use> uses, UUID accountId) {
        Use use = uses.get(accountId);
        return use == null ? null : use.last();
    }

    private static String email(MarketplaceAccountEntity account) {
        return account.getLoginId() == null ? "" : account.getLoginId().toLowerCase(Locale.ROOT);
    }
}
