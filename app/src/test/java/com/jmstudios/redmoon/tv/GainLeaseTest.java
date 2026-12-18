/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.jmstudios.redmoon.tv;

import static org.junit.Assert.*;
import org.junit.Test;

public class GainLeaseTest {
    private static final class Fake implements GainLease.Bank {
        int blue, writes;
        boolean changed, lost;
        public int readChecked() {
            if (changed) throw new IllegalStateException("other bank");
            return blue;
        }
        public void compareAndSet(int expected, int value) {
            if (readChecked() != expected) throw new IllegalStateException();
            writes++;
            blue = value;
            if (lost) { lost = false; throw new IllegalStateException("lost reply"); }
        }
    }
    private final Fake bank = new Fake();
    private final GainLease lease = new GainLease(bank);
    @Test public void monotonicBoundedAndDoesNotWriteTwice() throws Exception {
        int previous = 0;
        for (int i = 0; i <= 100; i++) {
            int next = GainLease.target(i);
            assertTrue(next <= previous && next >= -20);
            lease.apply(next);
            lease.apply(next);
            previous = next;
        }
        assertEquals(20, bank.writes);
        lease.release();
        assertEquals(0, bank.blue);
        assertEquals(21, bank.writes);
    }
    @Test public void unknownResultRestored() throws Exception {
        bank.lost = true;
        try { lease.apply(-8); fail(); } catch (IllegalStateException expected) {}
        lease.release();
        assertEquals(0, bank.blue);
    }
    @Test public void restartBeforeOrAfterSetAndAfterCleanup() throws Exception {
        for (int v : new int[] {-3, -4, 0}) {
            bank.blue = v;
            new GainLease(bank).recover(-3, -4);
            assertEquals(0, bank.blue);
        }
        assertEquals(2, bank.writes);
    }
    @Test public void otherCalibrationWins() throws Exception {
        lease.apply(-3);
        bank.blue = -10;
        try { lease.apply(-7); fail(); } catch (IllegalStateException expected) {}
        try { lease.release(); fail(); } catch (IllegalStateException expected) {}
        assertEquals(-10, bank.blue);
        assertEquals(1, bank.writes);
    }
    @Test public void neverWritesOtherBank() throws Exception {
        lease.apply(-5);
        bank.changed = true;
        try { lease.release(); fail(); } catch (IllegalStateException expected) {}
        assertEquals(1, bank.writes);
        bank.changed = false;
        lease.release();
        assertEquals(0, bank.blue);
    }
    @Test public void rejectNonNeutralStartAndCorruptRecovery() throws Exception {
        bank.blue = -2;
        try { lease.recover(0, 0); fail(); } catch (IllegalStateException expected) {}
        try { lease.recover(-2, -21); fail(); } catch (IllegalArgumentException expected) {}
        assertEquals(0, bank.writes);
    }
}
