package pmca.superapp.core;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/**
 * Remote pairing (docs/specs/remote-api.md): a 6-digit code shown on the camera, valid once for 5 minutes,
 * exchanged for a token; 5 wrong codes lock pairing for 60 s. Randomness and time are passed in, so this is
 * unit-tested; on the camera the Random is a SecureRandom. Plain JVM.
 */
public final class Pairing {
    public static final long CODE_MS = 5 * 60 * 1000L, LOCK_MS = 60 * 1000L;
    public static final int MAX_WRONG = 5;

    /** pair() results. */
    public static final int OK = 0, WRONG = 1, LOCKED = 2, NO_CODE = 3;

    private final Random random;
    private final Set<String> tokens = new HashSet<String>();
    private String code;
    private long codeUntil, lockedUntil;
    private int wrong;
    private String lastToken;

    public Pairing(Random random) {
        this.random = random;
    }

    /** Atomic outcome of {@link #exchange(String, long)} for concurrent callers. */
    public static final class Result {
        public final int status;
        public final String token;

        Result(int status, String token) {
            this.status = status;
            this.token = token;
        }
    }

    /** A new code to show on the screen; any earlier code stops working. */
    public synchronized String newCode(long now) {
        int n = random.nextInt(1000000);
        StringBuilder s = new StringBuilder(String.valueOf(n));
        while (s.length() < 6) s.insert(0, '0');
        code = s.toString();
        codeUntil = now + CODE_MS;
        return code;
    }

    /** OK (token in lastToken()), WRONG, LOCKED or NO_CODE (none shown, or expired). */
    public synchronized int pair(String given, long now) {
        return exchange(given, now).status;
    }

    /** Thread-safe pairing returning both status and the minted token atomically. */
    public synchronized Result exchange(String given, long now) {
        if (now < lockedUntil) return new Result(LOCKED, null);
        if (code == null || now > codeUntil) { code = null; return new Result(NO_CODE, null); }
        if (given == null || !same(code, given.trim())) {
            if (++wrong >= MAX_WRONG) {
                wrong = 0;
                lockedUntil = now + LOCK_MS;
                code = null;
                return new Result(LOCKED, null);
            }
            return new Result(WRONG, null);
        }
        code = null;
        wrong = 0;
        byte[] b = new byte[16];
        random.nextBytes(b);
        StringBuilder t = new StringBuilder();
        for (byte x : b) t.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
        lastToken = t.toString();
        tokens.add(lastToken);
        return new Result(OK, lastToken);
    }

    public synchronized String lastToken() { return lastToken; }

    /** "Bearer <token>" header value or a bare token. */
    public synchronized boolean authorized(String header) {
        if (header == null) return false;
        String t = header.startsWith("Bearer ") ? header.substring(7).trim() : header.trim();
        for (String k : tokens) if (same(k, t)) return true;
        return false;
    }

    /** "Forget remotes". */
    public synchronized void forgetAll() { tokens.clear(); }

    public synchronized int paired() { return tokens.size(); }

    /** Constant-time compare for equal lengths. */
    private static boolean same(String a, String b) {
        if (a.length() != b.length()) return false;
        int d = 0;
        for (int i = 0; i < a.length(); i++) d |= a.charAt(i) ^ b.charAt(i);
        return d == 0;
    }
}
