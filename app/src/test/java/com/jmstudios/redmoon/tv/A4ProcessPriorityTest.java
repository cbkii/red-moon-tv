/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.jmstudios.redmoon.tv;

import org.junit.Test;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class A4ProcessPriorityTest {
    private static final class Score implements A4ProcessPriority.Adjustment {
        int value;
        boolean fail;
        int closed;
        final List<Integer> attempts = new ArrayList<>();
        public int read() { return value; }
        public void write(int next) throws IOException {
            attempts.add(next);
            if (fail) throw new IOException("unavailable");
            value = next;
        }
        public void close() { closed++; }
    }

    @Test public void onlyForegroundServiceAndOnlyOncePerLease() {
        Score score = new Score();
        A4ProcessPriority trial = new A4ProcessPriority(score);
        for (int value : new int[]{0, 50, 99, 100, 199, 201, 900}) {
            score.value = value;
            trial.onRead();
        }
        assertTrue(score.attempts.isEmpty());
        score.value = 200;
        trial.onRead();
        trial.onRead();
        assertEquals(99, score.value);
        trial.close();
        trial.close();
        trial.onRead();
        assertEquals(Arrays.asList(99, 200), score.attempts);
        assertEquals(1, score.closed);
    }

    @Test public void noFightOrUndoAfterAndroidChangesPriority() {
        Score score = new Score();
        score.value = 200;
        try (A4ProcessPriority trial = new A4ProcessPriority(score)) {
            trial.onRead();
            score.value = 200;
            trial.onRead();
            score.value = 0;
        }
        assertEquals(Arrays.asList(99), score.attempts);
        assertEquals(0, score.value);
    }

    @Test public void unavailableScoreIsOptionalAndNeverRetried() {
        Score score = new Score();
        score.value = 200;
        score.fail = true;
        try (A4ProcessPriority trial = new A4ProcessPriority(score)) {
            trial.onRead();
            trial.onRead();
        }
        assertEquals(Arrays.asList(99), score.attempts);
        assertEquals(200, score.value);
        assertEquals(1, score.closed);
    }
}
