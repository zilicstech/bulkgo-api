package com.bulkorder.api.mail;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MailParser {
    private static final Pattern CODE = Pattern.compile("\\b(\\d{6})\\b");
    private MailParser() {
    }

    public static Optional<String> otp(String subject, String body) {
        String text = ((subject == null ? "" : subject) + "\n" + (body == null ? "" : body)).toLowerCase(Locale.ROOT);
        if (!text.contains("otp") && !text.contains("code") && !text.contains("verification") && !text.contains("one time")) {
            return Optional.empty();
        }
        Matcher matcher = CODE.matcher(subject + "\n" + body);
        if (matcher.find()) {
            return Optional.of(matcher.group(1));
        }
        return Optional.empty();
    }

    public static Optional<TrackingHit> tracking(String subject, String body) {
        String raw = (subject == null ? "" : subject) + "\n" + (body == null ? "" : body);
        String text = raw.toLowerCase(Locale.ROOT);
        String type = null;
        if (text.contains("out for delivery")) {
            type = "OUT_FOR_DELIVERY";
        } else if (text.contains("delivered")) {
            type = "DELIVERED";
        } else if (text.contains("shipped")) {
            type = "SHIPPED";
        } else if (text.contains("order confirmed") || text.contains("order placed") || text.contains("thanks for your order")) {
            type = "CONFIRMED";
        }
        if (type == null) {
            return Optional.empty();
        }
        Matcher matcher = Pattern.compile("OD\\d{10,}").matcher(raw.toUpperCase(Locale.ROOT));
        String orderId = matcher.find() ? matcher.group() : "";
        String summary = subject == null || subject.isBlank() ? type : subject.trim();
        return Optional.of(new TrackingHit(
                type,
                orderId,
                summary.length() > 500 ? summary.substring(0, 500) : summary,
                deliveryCode(type, text, raw)));
    }

    private static String deliveryCode(String type, String text, String raw) {
        boolean delivery = "OUT_FOR_DELIVERY".equals(type)
                || text.contains("delivery code")
                || text.contains("delivery otp")
                || text.contains("otp to receive");
        if (!delivery) {
            return null;
        }
        Matcher named = Pattern.compile("(?i)(?:delivery\\s+(?:otp|code|pin)|otp\\s+to\\s+receive|otp)[^\\d]{0,30}(\\d{4,8})")
                .matcher(raw);
        if (named.find()) {
            return named.group(1);
        }
        Matcher any = CODE.matcher(raw);
        return any.find() ? any.group(1) : null;
    }

    public static String alias(String to) {
        if (to == null) {
            return "";
        }
        String value = to.toLowerCase(Locale.ROOT);
        int at = value.indexOf('@');
        String local = at < 0 ? value : value.substring(0, at);
        int plus = local.indexOf('+');
        if (plus >= 0 && plus < local.length() - 1) {
            return local.substring(plus + 1).trim();
        }
        return local.trim();
    }

    /**
     * Every form of a recipient that might be saved on an account: the full
     * address, the plus tag, and the part before the @. A Flipkart code sent
     * straight to the account's own address matches the first of these.
     */
    public static List<String> recipientKeys(String to) {
        if (to == null) {
            return List.of();
        }
        String value = to.trim().toLowerCase(Locale.ROOT);
        if (value.isEmpty()) {
            return List.of();
        }
        List<String> keys = new ArrayList<>();
        keys.add(value);
        int at = value.indexOf('@');
        String local = at < 0 ? value : value.substring(0, at);
        int plus = local.indexOf('+');
        if (plus >= 0 && plus < local.length() - 1) {
            addKey(keys, local.substring(plus + 1).trim());
        }
        addKey(keys, local.trim());
        return keys;
    }

    private static void addKey(List<String> keys, String key) {
        if (!key.isEmpty() && !keys.contains(key)) {
            keys.add(key);
        }
    }

    public record TrackingHit(String type, String externalOrderId, String summary, String deliveryCode) {
    }
}
