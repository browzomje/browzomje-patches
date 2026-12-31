package app.browzomje.extension.pinterest;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Password-to-account mapping for the launch lock screen.
 *
 * <p>Pure Java with no Android types, so the production code runs in the JVM regression test.
 * Each saved Pinterest account id owns at most one PIN hash. Only a salted PBKDF2 hash is kept,
 * never the PIN. Multiple accounts may share the same PIN; when a typed PIN matches more than
 * one account, the lock screen lets the user choose which of those accounts to open.
 */
final class AccountLockStore {
    private AccountLockStore() {}

    /** Minimal string key/value store; backed by SharedPreferences at runtime. */
    interface Kv {
        String get(String key);
        Map<String, String> all();
        void put(String key, String value);
        void remove(String key);
    }

    enum SetResult { OK, INVALID_ID, TOO_SHORT, TOO_LONG, NOT_NUMERIC, FAILED }

    static final String KEY_FAILS = "fails";
    static final String KEY_LOCKED_UNTIL = "locked_until";
    static final String KEY_TIMEOUT_MIN = "timeout_min";
    static final String ACCOUNT_PREFIX = "acct_";
    static final int MIN_LENGTH = 4;
    static final int MAX_LENGTH = 12;
    static final int ITERATIONS = 60_000;
    static final int FREE_ATTEMPTS = 5;
    static final long BASE_LOCKOUT_MS = 30_000L;
    static final long MAX_LOCKOUT_MS = 15L * 60_000L;
    static final int DEFAULT_TIMEOUT_MIN = 5;
    static final int[] TIMEOUT_OPTIONS_MIN = {0, 1, 5, 15, 60, 180};

    private static final SecureRandom RANDOM = new SecureRandom();

    static boolean validId(String id) {
        return id != null && id.matches("[0-9]{1,24}");
    }

    static boolean isEnabled(Kv kv) {
        return configuredCount(kv) > 0;
    }

    static int timeoutMinutes(Kv kv) {
        int value = (int) parseLong(kv.get(KEY_TIMEOUT_MIN));
        if (kv.get(KEY_TIMEOUT_MIN) == null) return DEFAULT_TIMEOUT_MIN;
        for (int allowed : TIMEOUT_OPTIONS_MIN) {
            if (allowed == value) return value;
        }
        return DEFAULT_TIMEOUT_MIN;
    }

    static void setTimeoutMinutes(Kv kv, int minutes) {
        for (int allowed : TIMEOUT_OPTIONS_MIN) {
            if (allowed == minutes) {
                kv.put(KEY_TIMEOUT_MIN, Integer.toString(minutes));
                return;
            }
        }
        kv.put(KEY_TIMEOUT_MIN, Integer.toString(DEFAULT_TIMEOUT_MIN));
    }

    static long timeoutMs(Kv kv) {
        return timeoutMinutes(kv) * 60_000L;
    }

    static boolean hasPassword(Kv kv, String id) {
        return validId(id) && kv.get(ACCOUNT_PREFIX + id) != null;
    }

    static int configuredCount(Kv kv) {
        int count = 0;
        for (String key : kv.all().keySet()) {
            if (key.startsWith(ACCOUNT_PREFIX) && validId(key.substring(ACCOUNT_PREFIX.length()))) count++;
        }
        return count;
    }

    static void clear(Kv kv, String id) {
        if (validId(id)) kv.remove(ACCOUNT_PREFIX + id);
    }

    /** Sets or replaces the PIN of one account. Multiple accounts may share the same PIN. */
    static SetResult setPassword(Kv kv, String id, char[] password) {
        if (!validId(id)) return SetResult.INVALID_ID;
        if (password == null || password.length < MIN_LENGTH) return SetResult.TOO_SHORT;
        if (password.length > MAX_LENGTH) return SetResult.TOO_LONG;
        for (char c : password) {
            if (c < '0' || c > '9') return SetResult.NOT_NUMERIC; // the lock screen only has a number pad
        }
        try {
            byte[] salt = new byte[16];
            RANDOM.nextBytes(salt);
            String algorithm = pickAlgorithm();
            byte[] hash = derive(algorithm, password, salt, ITERATIONS);
            kv.put(ACCOUNT_PREFIX + id, tag(algorithm) + "$" + ITERATIONS + "$" + hex(salt) + "$" + hex(hash));
            return SetResult.OK;
        } catch (GeneralSecurityException | RuntimeException failed) {
            return SetResult.FAILED;
        }
    }

    /**
     * Verifies a password against one specific saved account id.
     * Used before changing or disabling an existing account's PIN.
     */
    static boolean verifyAccount(Kv kv, String id, char[] password) {
        if (!validId(id) || password == null || password.length == 0) return false;
        String stored = kv.get(ACCOUNT_PREFIX + id);
        return stored != null && verify(stored, password);
    }

    /**
     * Returns all account ids matching this password in sorted order. Every stored entry is hashed
     * even after a hit, so timing does not reveal how many accounts are configured or which matched.
     */
    static List<String> matchAll(Kv kv, char[] password) {
        List<String> matches = new ArrayList<>();
        if (password == null || password.length == 0) return matches;
        TreeMap<String, String> sorted = new TreeMap<>(kv.all());
        for (Map.Entry<String, String> entry : sorted.entrySet()) {
            String key = entry.getKey();
            if (!key.startsWith(ACCOUNT_PREFIX)) continue;
            String id = key.substring(ACCOUNT_PREFIX.length());
            if (!validId(id)) continue;
            if (verify(entry.getValue(), password)) matches.add(id);
        }
        return matches;
    }

    /** Returns the first account id owning this password, or null. */
    static String match(Kv kv, char[] password) {
        List<String> matches = matchAll(kv, password);
        return matches.isEmpty() ? null : matches.get(0);
    }

    private static boolean verify(String stored, char[] password) {
        if (stored == null) return false;
        String[] parts = stored.split("\\$");
        if (parts.length != 4) return false;
        try {
            String algorithm = algorithmFor(parts[0]);
            if (algorithm == null) return false;
            int iterations = Integer.parseInt(parts[1]);
            if (iterations < 1000 || iterations > 5_000_000) return false;
            byte[] expected = unhex(parts[3]);
            byte[] actual = derive(algorithm, password, unhex(parts[2]), iterations);
            return MessageDigest.isEqual(expected, actual);
        } catch (GeneralSecurityException | RuntimeException malformed) {
            return false;
        }
    }

    /** Milliseconds the screen must stay locked out, or 0. */
    static long lockoutRemaining(Kv kv, long now) {
        long until = parseLong(kv.get(KEY_LOCKED_UNTIL));
        return until > now ? until - now : 0L;
    }

    /** Persists one failed attempt; the fifth and later failures start an escalating wait. */
    static void recordFailure(Kv kv, long now) {
        int fails = (int) Math.min(parseLong(kv.get(KEY_FAILS)) + 1, 1000);
        kv.put(KEY_FAILS, Integer.toString(fails));
        if (fails >= FREE_ATTEMPTS) {
            int doublings = Math.min(fails - FREE_ATTEMPTS, 10);
            long wait = Math.min(BASE_LOCKOUT_MS << doublings, MAX_LOCKOUT_MS);
            kv.put(KEY_LOCKED_UNTIL, Long.toString(now + wait));
        }
    }

    static void recordSuccess(Kv kv) {
        kv.remove(KEY_FAILS);
        kv.remove(KEY_LOCKED_UNTIL);
    }

    private static String pickAlgorithm() {
        try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return "PBKDF2WithHmacSHA256";
        } catch (GeneralSecurityException unavailable) {
            return "PBKDF2WithHmacSHA1";
        }
    }

    private static String tag(String algorithm) {
        return algorithm.endsWith("SHA256") ? "s256" : "s1";
    }

    private static String algorithmFor(String tag) {
        if ("s256".equals(tag)) return "PBKDF2WithHmacSHA256";
        if ("s1".equals(tag)) return "PBKDF2WithHmacSHA1";
        return null;
    }

    private static byte[] derive(String algorithm, char[] password, byte[] salt, int iterations)
            throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, 256);
        try {
            return SecretKeyFactory.getInstance(algorithm).generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    private static long parseLong(String value) {
        if (value == null) return 0L;
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException bad) {
            return 0L;
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) out.append(Character.forDigit((b >> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
        return out.toString();
    }

    private static byte[] unhex(String text) {
        if (text.length() % 2 != 0) throw new IllegalArgumentException("odd hex");
        byte[] out = new byte[text.length() / 2];
        for (int i = 0; i < out.length; i++) {
            int hi = Character.digit(text.charAt(2 * i), 16);
            int lo = Character.digit(text.charAt(2 * i + 1), 16);
            if (hi < 0 || lo < 0) throw new IllegalArgumentException("bad hex");
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }
}
