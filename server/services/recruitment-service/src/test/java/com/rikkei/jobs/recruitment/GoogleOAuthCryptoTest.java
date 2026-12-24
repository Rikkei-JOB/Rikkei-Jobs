package com.rikkei.jobs.recruitment;
import com.rikkei.jobs.recruitment.config.GoogleOAuthCrypto;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class GoogleOAuthCryptoTest {
    static final String KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";
    @Test void encryptsWithFreshNonceAndBindsToRecord() {
        var crypto = new GoogleOAuthCrypto(KEY, "k1", "{}");
        String first = crypto.encrypt("private-refresh", "company:A"), second = crypto.encrypt("private-refresh", "company:A");
        assertNotEquals(first, second); assertFalse(first.contains("private-refresh"));
        assertEquals("private-refresh", crypto.decrypt(first, "company:A"));
        assertThrows(RuntimeException.class, () -> crypto.decrypt(first, "company:B"));
        assertThrows(RuntimeException.class, () -> new GoogleOAuthCrypto("AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE=", "k1", "{}").decrypt(first, "company:A"));
    }
    @Test void rotationReadsOldKeyAndWritesOnlyCurrentKey() {
        var old = new GoogleOAuthCrypto(KEY, "old", "{}");
        var rotated = new GoogleOAuthCrypto("AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE=", "new",
            "{\"old\":\"" + KEY + "\"}");
        assertEquals("secret", rotated.decrypt(old.encrypt("secret", "a"), "a"));
        assertTrue(rotated.encrypt("secret", "a").startsWith("v1.new."));
    }
}
