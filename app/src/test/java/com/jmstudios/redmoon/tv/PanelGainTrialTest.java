/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.jmstudios.redmoon.tv;

import java.io.IOException;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class PanelGainTrialTest {
    static class Fake implements PanelGainTrial.Panel {
        int value;
        boolean valid = true, lost;
        List<Integer> writes = new ArrayList<>();
        public boolean measuredContext() { return valid; }
        public int read() { return value; }
        public int set(int target) throws IOException {
            writes.add(target);
            value = target;
            if (lost && target != 0) throw new IOException();
            return 0;
        }
    }
    @Test public void normalAndInterruptedRestore() throws Exception {
        Fake f = new Fake();
        PanelGainTrial.run(f, () -> assertEquals(-20, f.value));
        assertEquals(Arrays.asList(-20, 0), f.writes);
        assertThrows(InterruptedException.class, () -> PanelGainTrial.run(f, () -> { throw new InterruptedException(); }));
        assertEquals(0, f.value);
    }
    @Test public void lostReplyReadBeforeRestore() {
        Fake f = new Fake();
        f.lost = true;
        assertThrows(IOException.class, () -> PanelGainTrial.run(f, () -> fail()));
        assertEquals(Arrays.asList(-20, 0), f.writes);
    }
    @Test public void neverOverwriteOtherSettings() {
        Fake f = new Fake();
        f.value = 1;
        assertThrows(IllegalStateException.class, () -> PanelGainTrial.run(f, () -> fail()));
        assertTrue(f.writes.isEmpty());
        f.value = 0;
        assertThrows(IllegalStateException.class, () -> PanelGainTrial.run(f, () -> f.value = -3));
        assertEquals(-3, f.value);
        f.value = 0;
        assertThrows(IllegalStateException.class, () -> PanelGainTrial.run(f, () -> f.valid = false));
        assertEquals(Arrays.asList(-20, -20), f.writes);
    }
}
