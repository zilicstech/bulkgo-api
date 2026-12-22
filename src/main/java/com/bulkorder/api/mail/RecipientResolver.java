package com.bulkorder.api.mail;

import com.bulkorder.api.store.TenantModuleStore;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Picks the Flipkart account a message was written for. Every account forwards
 * into one Gmail inbox, so Delivered-To and X-Forwarded-To name that inbox.
 * The account is the address in To: the person the code was sent to.
 */
public final class RecipientResolver {
    private static final Pattern EMAIL = Pattern.compile("[a-z0-9._%+\\-]+@[a-z0-9.\\-]+\\.[a-z]{2,}");
    private static final Pattern TO_LINE = Pattern.compile("(?im)^[ \\t]*to:[ \\t]*(.+)$");
    private static final List<String> TO_HEADERS = List.of("To", "X-Original-To", "Original-To", "Resent-To");

    private RecipientResolver() {
    }

    public static Optional<TenantModuleStore.FlipkartRecipient> resolve(
            List<TenantModuleStore.FlipkartRecipient> accounts,
            GmailClient.MailView mail) {
        if (accounts == null || accounts.isEmpty() || mail == null) {
            return Optional.empty();
        }
        Set<String> inbox = new LinkedHashSet<>();
        inbox.addAll(emails(mail.header("Delivered-To")));
        inbox.addAll(emails(mail.header("X-Forwarded-To")));

        List<String> intended = new ArrayList<>();
        for (String header : TO_HEADERS) {
            addEmails(intended, mail.header(header));
        }
        for (String forwarded : emails(mail.header("X-Forwarded-For"))) {
            if (!inbox.contains(forwarded)) {
                addEmail(intended, forwarded);
            }
        }
        Matcher lines = TO_LINE.matcher(mail.body() == null ? "" : mail.body());
        while (lines.find()) {
            addEmails(intended, lines.group(1));
        }

        List<String> specific = intended.stream().filter(address -> !inbox.contains(address)).toList();
        Optional<TenantModuleStore.FlipkartRecipient> match = unique(accounts, specific);
        if (match.isPresent()) {
            return match;
        }
        return unique(accounts, emails(mail.header("To")));
    }

    private static Optional<TenantModuleStore.FlipkartRecipient> unique(
            List<TenantModuleStore.FlipkartRecipient> accounts,
            List<String> addresses) {
        TenantModuleStore.FlipkartRecipient found = null;
        for (String address : addresses) {
            for (TenantModuleStore.FlipkartRecipient account : accounts) {
                if (!owns(account, address)) {
                    continue;
                }
                if (found != null && !found.id().equals(account.id())) {
                    return Optional.empty();
                }
                found = account;
            }
        }
        return Optional.ofNullable(found);
    }

    static boolean owns(TenantModuleStore.FlipkartRecipient account, String address) {
        return same(account.loginId(), address) || same(emailAlias(account.mailboxAlias()), address);
    }

    private static String emailAlias(String alias) {
        if (alias == null || !alias.contains("@")) {
            return null;
        }
        return alias;
    }

    private static boolean same(String value, String address) {
        return value != null && address != null && address.equals(value.trim().toLowerCase(Locale.ROOT));
    }

    private static void addEmails(List<String> into, String header) {
        for (String email : emails(header)) {
            addEmail(into, email);
        }
    }

    private static void addEmail(List<String> into, String email) {
        if (!into.contains(email)) {
            into.add(email);
        }
    }

    static List<String> emails(String header) {
        if (header == null || header.isBlank()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        Matcher matcher = EMAIL.matcher(header.toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            addEmail(values, matcher.group());
        }
        return values;
    }
}
