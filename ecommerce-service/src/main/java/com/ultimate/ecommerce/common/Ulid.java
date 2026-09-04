package com.ultimate.ecommerce.common;

import java.security.SecureRandom;
import java.time.Instant;

/**
 * Minimal Crockford-base32 ULID generator — 26 chars, lexicographically sortable by time.
 * Order ids are {@code "ord_" + ULID}, which matches the envelope regex {@code ^ord_[A-Za-z0-9]+$}.
 */
public final class Ulid {

    private static final char[] ENCODING = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();

    private Ulid() {}

    public static String next() {
        long ts = Instant.now().toEpochMilli();
        byte[] rnd = new byte[10];
        RANDOM.nextBytes(rnd);

        char[] out = new char[26];
        // 48-bit timestamp -> first 10 chars
        for (int i = 9; i >= 0; i--) {
            out[i] = ENCODING[(int) (ts & 0x1F)];
            ts >>>= 5;
        }
        // 80-bit randomness -> last 16 chars
        int bitBuffer = 0;
        int bitCount = 0;
        int idx = 10;
        for (byte b : rnd) {
            bitBuffer = (bitBuffer << 8) | (b & 0xFF);
            bitCount += 8;
            while (bitCount >= 5 && idx < 26) {
                bitCount -= 5;
                out[idx++] = ENCODING[(bitBuffer >>> bitCount) & 0x1F];
            }
        }
        while (idx < 26) {
            out[idx++] = ENCODING[0];
        }
        return new String(out);
    }

    public static String orderId() {
        return "ord_" + next();
    }
}
