package org.junit;

import java.util.Arrays;

/** The subset of JUnit 4's Assert the ported tests use, with the same overloads. */
public final class Assert {
    private Assert() {}

    public static void assertTrue(boolean c) { assertTrue(null, c); }

    public static void assertTrue(String msg, boolean c) {
        if (!c) throw new AssertionError(msg == null ? "expected true" : msg);
    }

    public static void assertFalse(boolean c) { assertTrue(null, !c); }

    public static void assertEquals(long exp, long got) {
        if (exp != got) throw new AssertionError("expected <" + exp + "> got <" + got + ">");
    }

    public static void assertEquals(double exp, double got, double delta) {
        if (Double.compare(exp, got) != 0 && !(Math.abs(exp - got) <= delta))
            throw new AssertionError("expected <" + exp + "> got <" + got + "> (±" + delta + ")");
    }

    public static void assertEquals(Object exp, Object got) {
        if (exp == null ? got != null : !exp.equals(got))
            throw new AssertionError("expected <" + exp + "> got <" + got + ">");
    }

    public static void assertNull(Object o) {
        if (o != null) throw new AssertionError("expected null got <" + o + ">");
    }

    public static void assertSame(Object exp, Object got) {
        if (exp != got) throw new AssertionError("expected same <" + exp + "> got <" + got + ">");
    }

    public static void assertArrayEquals(int[] exp, int[] got) {
        if (!Arrays.equals(exp, got))
            throw new AssertionError("expected " + Arrays.toString(exp) + " got " + Arrays.toString(got));
    }
}
