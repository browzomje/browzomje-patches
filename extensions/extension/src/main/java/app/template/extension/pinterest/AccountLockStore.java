package app.browzomje.extension.pinterest;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Map;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Password-to-account mapping for the launch lock screen.
 *
 * <p>Pure Java with no Android types, so the production code runs in the JVM regression test.
 * Each saved Pinterest account id owns at most one password. Only a salted PBKDF2 hash is kept,
 * never the password. Two accounts can never share a password, because the typed password is
 * the only thing that selects the account.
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

    enum SetResult { OK, INVALID_ID, TOO_SHORT, TOO_LONG, NOT_NUMERIC, DUPLICATE, FAILED }

    static final String KEY_ENABLED = "enabled";
    static final String KEY_FAILS = "fails";
    static final String KEY_LOCKED_UNTIL = "locked_until";
    static final String ACCOUNT_PREFIX = "acct_";
    static final int MIN_LENGTH = 4;
    static final int MAX_LENGTH = 12;
    static final int ITERATIONS = 60_000;
    static final int FREE_ATTEMPTS = 5;
    static final long BASE_LOCKOUT_MS = 30_000L;
    static final long MAX_LOCKOUT_MS = 15L * 60_000L;

    private static final SecureRandom RANDOM = new SecureRandom();

    static boolean validId(String id) {
        return id != null && id.matches("[0-9]{1,24}");
    }

    static boolean isEnabled(Kv kv) {
        return "1".equals(kv.get(KEY_ENABLED));
    }

    static void setEnabled(Kv kv, boolean enabled) {
        kv.put(KEY_ENABLED, enabled ? "1" : "0");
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

    /** Sets or replaces the password of one account. */
    static SetResult setPassword(Kv kv, String id, char[] password) {
        if (!validId(id)) return SetResult.INVALID_ID;
        if (password == null || password.length < MIN_LENGTH) return SetResult.TOO_SHORT;
        if (password.length > MAX_LENGTH) return SetResult.TOO_LONG;
        for (char c : password) {
            if (c < '0' || c > '9') return SetResult.NOT_NUMERIC; // the lock screen only has a number pad
        }
        String owner = match(kv, password);
        if (owner != null && !owner.equals(id)) return SetResult.DUPLICATE;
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
     * Returns the account id owning this password, or null. Every stored entry is hashed even
     * after a hit, so timing does not reveal how many accounts are configured or which matched.
     */
    static String match(Kv kv, char[] password) {
        if (password == null || password.length == 0) return null;
        String found = null;
        for (Map.Entry<String, String> entry : kv.all().entrySet()) {
            String key = entry.getKey();
            if (!key.startsWith(ACCOUNT_PREFIX)) continue;
            String id = key.substring(ACCOUNT_PREFIX.length());
            if (!validId(id)) continue;
            if (verify(entry.getValue(), password) && found == null) found = id;
        }
        return found;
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
