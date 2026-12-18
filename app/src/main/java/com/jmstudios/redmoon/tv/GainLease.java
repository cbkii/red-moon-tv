/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.jmstudios.redmoon.tv;

/** Exactly one measured consumer bank. Red and green are guards, never write targets. */
final class GainLease {
    interface Bank {
        int readChecked() throws Exception;
        void compareAndSet(int expected, int value) throws Exception;
    }
    private final Bank bank;
    private int confirmed, pending;
    GainLease(Bank bank) { this.bank = bank; }

    static int target(int strength) {
        if (strength < 0 || strength > 100) throw new IllegalArgumentException("Strength");
        return strength == 0 ? 0 : -Math.max(1, (strength + 2) / 5);
    }
    static void check(int value) {
        if (value < -20 || value > 0) throw new IllegalArgumentException("Outside gain limits");
    }
    void recover(int before, int after) throws Exception {
        check(before); check(after);
        int actual = bank.readChecked();
        if (actual == 0) return; // The departing worker may already have restored.
        if (actual != before && actual != after) throw new IllegalStateException("Unowned calibration");
        bank.compareAndSet(actual, 0);
        if (bank.readChecked() != 0) throw new IllegalStateException("Unconfirmed recovery");
    }
    void apply(int target) throws Exception {
        check(target);
        if (bank.readChecked() != confirmed) throw new IllegalStateException("Gain changed externally");
        if (confirmed == target) return;
        pending = target;
        bank.compareAndSet(confirmed, target);
        if (bank.readChecked() != target) throw new IllegalStateException("Unconfirmed gain");
        confirmed = target;
    }
    void release() throws Exception {
        recover(confirmed, pending);
        confirmed = pending = 0;
    }
}
