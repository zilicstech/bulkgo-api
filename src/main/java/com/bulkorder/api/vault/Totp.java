package com.bulkorder.api.vault;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.time.Instant;

/**
 * The six digit code an authenticator app shows, from the setup key the site
 * gave once. Amazon, Google, and the phone all follow RFC 6238: the key and the
 * current thirty second step decide the digits, so nothing is sent anywhere.
 */
public final class Totp {
    private static final int STEP_SECONDS = 30;
    private static final int DIGITS = 6;
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    private Totp() {
    }

    /** Strips the spaces and padding people paste along with a setup key. */
    public static String clean(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("otpauth://")) {
            int start = trimmed.indexOf("secret=");
            if (start >= 0) {
                int end = trimmed.indexOf('&', start);
                trimmed = end < 0 ? trimmed.substring(start + 7) : trimmed.substring(start + 7, end);
            }
        }
        return trimmed.replaceAll("[\\s-]", "").replace("=", "").toUpperCase();
    }

    /** True when the key is base32 and long enough to make a code. */
    public static boolean valid(String secret) {
        String key = clean(secret);
        if (key.length() < 16) {
            return false;
        }
        for (int index = 0; index < key.length(); index++) {
            if (ALPHABET.indexOf(key.charAt(index)) < 0) {
                return false;
            }
        }
        return true;
    }

    public static String code(String secret) {
        return code(secret, Instant.now());
    }

    public static String code(String secret, Instant at) {
        byte[] key = decode(clean(secret));
        long counter = at.getEpochSecond() / STEP_SECONDS;
        byte[] message = ByteBuffer.allocate(8).putLong(counter).array();
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] hash = mac.doFinal(message);
            int offset = hash[hash.length - 1] & 0x0f;
            int binary = ((hash[offset] & 0x7f) << 24)
                    | ((hash[offset + 1] & 0xff) << 16)
                    | ((hash[offset + 2] & 0xff) << 8)
                    | (hash[offset + 3] & 0xff);
            int value = binary % (int) Math.pow(10, DIGITS);
            return String.format("%0" + DIGITS + "d", value);
        } catch (Exception ex) {
            throw new IllegalStateException("Could not build the authenticator code.", ex);
        }
    }

    /** Seconds left before the shown code rolls over. */
    public static int secondsLeft() {
        return secondsLeft(Instant.now());
    }

    public static int secondsLeft(Instant at) {
        return STEP_SECONDS - (int) (at.getEpochSecond() % STEP_SECONDS);
    }

    private static byte[] decode(String base32) {
        if (base32.isEmpty()) {
            throw new IllegalArgumentException("The authenticator key is empty.");
        }
        int bits = 0;
        int value = 0;
        byte[] out = new byte[base32.length() * 5 / 8];
        int written = 0;
        for (int index = 0; index < base32.length(); index++) {
            int digit = ALPHABET.indexOf(base32.charAt(index));
            if (digit < 0) {
                throw new IllegalArgumentException("The authenticator key has a character that is not base32.");
            }
            value = (value << 5) | digit;
            bits += 5;
            if (bits >= 8) {
                out[written++] = (byte) (value >>> (bits - 8));
                bits -= 8;
            }
        }
        if (written == out.length) {
            return out;
        }
        byte[] exact = new byte[written];
        System.arraycopy(out, 0, exact, 0, written);
        return exact;
    }
}
