package com.bulkorder.api.store;

import com.bulkorder.api.domain.FlipkartOrderRunEntity;
import com.bulkorder.api.domain.MarketplaceAccountEntity;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AccountRotationTest {
    @Test
    void firstOrderTakesTheUnusedAccountsInEmailOrder() {
        List<MarketplaceAccountEntity> accounts = accounts(10);
        List<String> chosen = emails(AccountRotation.pick(accounts, Map.of(), 5));
        assertEquals(List.of("user01@mobogv.net", "user02@mobogv.net", "user03@mobogv.net", "user04@mobogv.net", "user05@mobogv.net"), chosen);
    }

    @Test
    void nextOrderSkipsAccountsAlreadyUsedToday() {
        List<MarketplaceAccountEntity> accounts = accounts(10);
        Instant first = Instant.parse("2026-12-15T04:00:00Z");
        Instant second = Instant.parse("2026-12-15T05:00:00Z");
        List<FlipkartOrderRunEntity> runs = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            runs.add(run(accounts.get(i).getId(), first));
        }
        Map<UUID, AccountRotation.Use> uses = AccountRotation.tally(runs, AccountRotation.startOfToday(second));
        List<String> chosen = emails(AccountRotation.pick(accounts, uses, 3));
        assertEquals(List.of("user06@mobogv.net", "user07@mobogv.net", "user08@mobogv.net"), chosen);
    }

    @Test
    void whenEveryAccountHasBeenUsedTheLeastUsedOnesAreChosen() {
        List<MarketplaceAccountEntity> accounts = accounts(10);
        Instant morning = Instant.parse("2026-12-15T04:00:00Z");
        Instant later = Instant.parse("2026-12-15T08:00:00Z");
        Instant now = Instant.parse("2026-12-15T09:00:00Z");
        List<FlipkartOrderRunEntity> runs = new ArrayList<>();
        for (MarketplaceAccountEntity account : accounts) {
            runs.add(run(account.getId(), morning));
        }
        runs.add(run(accounts.get(0).getId(), later));
        runs.add(run(accounts.get(1).getId(), later));
        Map<UUID, AccountRotation.Use> uses = AccountRotation.tally(runs, AccountRotation.startOfToday(now));
        List<String> chosen = emails(AccountRotation.pick(accounts, uses, 3));
        assertEquals(List.of("user03@mobogv.net", "user04@mobogv.net", "user05@mobogv.net"), chosen);
    }

    @Test
    void yesterdayDoesNotCount() {
        Instant justBeforeMidnight = LocalDate.of(2026, 12, 15).atTime(23, 59).atZone(ZoneId.of("Asia/Kolkata")).toInstant();
        Instant justAfterMidnight = LocalDate.of(2026, 12, 16).atTime(0, 1).atZone(ZoneId.of("Asia/Kolkata")).toInstant();
        MarketplaceAccountEntity account = accounts(1).get(0);
        Map<UUID, AccountRotation.Use> uses = AccountRotation.tally(
                List.of(run(account.getId(), justBeforeMidnight)),
                AccountRotation.startOfToday(justAfterMidnight));
        assertEquals(0, uses.size());
    }

    private static List<String> emails(List<MarketplaceAccountEntity> chosen) {
        return chosen.stream().map(MarketplaceAccountEntity::getLoginId).toList();
    }

    private static List<MarketplaceAccountEntity> accounts(int count) {
        List<MarketplaceAccountEntity> rows = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            MarketplaceAccountEntity account = new MarketplaceAccountEntity();
            account.setId(UUID.randomUUID());
            account.setLoginId("user" + String.format("%02d", i) + "@mobogv.net");
            account.setActive(true);
            rows.add(account);
        }
        return rows;
    }

    private static FlipkartOrderRunEntity run(UUID accountId, Instant createdAt) {
        FlipkartOrderRunEntity run = new FlipkartOrderRunEntity();
        run.setAccountId(accountId);
        run.setCreatedAt(createdAt);
        return run;
    }
}
