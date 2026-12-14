package com.elongatedorange.ophone.core.os;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DistinctFailuresTest {
    private static RuntimeException thrownAtA(String message) {
        return new IllegalStateException(message);
    }

    private static RuntimeException thrownAtB(String message) {
        return new IllegalStateException(message);
    }

    @Test
    void repeatsOfTheSameFailureAreReportedOnce() {
        DistinctFailures f = new DistinctFailures();
        assertTrue(f.firstTime(thrownAtA("frame 1")));
        assertFalse(f.firstTime(thrownAtA("frame 2")), "the message is ignored");
        assertFalse(f.firstTime(thrownAtA("frame 3")));
    }

    @Test
    void differentClassOrThrowSiteIsANewFailure() {
        DistinctFailures f = new DistinctFailures();
        assertTrue(f.firstTime(thrownAtA("x")));
        assertTrue(f.firstTime(thrownAtB("x")), "another throw site");
        assertTrue(f.firstTime(new IllegalArgumentException("x")), "another class");
    }

    @Test
    void differentCauseIsANewFailure() {
        DistinctFailures f = new DistinctFailures();
        RuntimeException cause1 = thrownAtA("c");
        RuntimeException cause2 = new UnsupportedOperationException("c");
        assertTrue(f.firstTime(wrap(cause1)));
        assertFalse(f.firstTime(wrap(thrownAtA("c"))));
        assertTrue(f.firstTime(wrap(cause2)));
    }

    private static RuntimeException wrap(Throwable cause) {
        return new RuntimeException("wrapped", cause);
    }

    @Test
    void stopsReportingAfterTheLimit() {
        DistinctFailures f = new DistinctFailures();
        for (int i = 0; i < DistinctFailures.LIMIT; i++) {
            Exception e = new Exception();
            e.setStackTrace(new StackTraceElement[] {new StackTraceElement("C", "m", "C.java", i)});
            assertTrue(f.firstTime(e));
        }
        assertTrue(f.full());
        assertFalse(f.firstTime(new IllegalArgumentException("new")));
    }

    @Test
    void survivesACauseCycle() {
        RuntimeException a = new RuntimeException("a");
        RuntimeException b = new RuntimeException("b", a);
        a.initCause(b);
        assertTrue(new DistinctFailures().firstTime(a));
    }
}
