package com.bulkorder.api;

import com.bulkorder.api.vault.Totp;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TotpTest {
    // RFC 6238 appendix B uses the ASCII key "12345678901234567890", which is
    // this string in base32. The published codes let us prove the maths.
    private static final String RFC_KEY = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";

    @Test
    void matchesThePublishedCodes() {
        assertEquals("287082", Totp.code(RFC_KEY, Instant.ofEpochSecond(59L)));
        assertEquals("081804", Totp.code(RFC_KEY, Instant.ofEpochSecond(1111111109L)));
        assertEquals("050471", Totp.code(RFC_KEY, Instant.ofEpochSecond(1111111111L)));
        assertEquals("005924", Totp.code(RFC_KEY, Instant.ofEpochSecond(1234567890L)));
    }

    @Test
    void holdsTheCodeForThirtySeconds() {
        assertEquals(Totp.code(RFC_KEY, Instant.ofEpochSecond(1234567890L)),
                Totp.code(RFC_KEY, Instant.ofEpochSecond(1234567899L)));
        assertEquals(30, Totp.secondsLeft(Instant.ofEpochSecond(1234567890L)));
        assertEquals(21, Totp.secondsLeft(Instant.ofEpochSecond(1234567899L)));
    }

    @Test
    void readsAKeyThatWasPastedFromTheSetupPage() {
        assertEquals("JBSWY3DPEHPK3PXP", Totp.clean("jbsw y3dp ehpk 3pxp"));
        assertEquals("JBSWY3DPEHPK3PXP", Totp.clean("otpauth://totp/Amazon:me?secret=JBSWY3DPEHPK3PXP&issuer=Amazon"));
    }

    @Test
    void rejectsAKeyThatIsNotBase32() {
        assertTrue(Totp.valid("JBSWY3DPEHPK3PXP"));
        assertFalse(Totp.valid("short"));
        assertFalse(Totp.valid("JBSWY3DPEHPK3PX1"));
    }
}
