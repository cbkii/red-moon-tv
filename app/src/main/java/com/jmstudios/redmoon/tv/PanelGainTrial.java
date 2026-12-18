/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.jmstudios.redmoon.tv;

/**
 * Short optical qualification only. Consumer two-point gain, never a factory adjustment.
 * Restrict to the recorded neutral baseline. No live schedule can select an unqualified path.
 */
public final class PanelGainTrial {
    static final String BLUE = "g_consumer_video__wb_2points_gain_b";
    static final int TARGET = -20;
    interface Panel {
        boolean measuredContext() throws Exception;
        int read() throws Exception;
        int set(int blue) throws Exception;
    }
    interface Observation { void run() throws Exception; }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }

    static void run(Panel panel, Observation observation) throws Exception {
        check(panel.measuredContext(), "Different input, range, picture mode, HDR or calibration");
        int original = panel.read();
        check(original == 0, "Original blue gain differs from measured baseline");
        try {
            check(panel.set(TARGET) == 0, "Setter rejected or outcome unknown");
            check(panel.measuredContext() && panel.read() == TARGET, "Readback mismatch");
            observation.run();
        } finally {
            // Inspect even after a lost reply. Never write into another picture bank or
            // clobber an intervening adjustment. No blind retry of either setter.
            check(panel.measuredContext(), "Context changed, check original TV bank manually");
            int current = panel.read();
            if (current == TARGET) {
                check(panel.set(original) == 0, "Restore uncertain, inspect TV Settings");
            }
            check(panel.measuredContext() && panel.read() == original,
                "Original gain not confirmed, inspect TV Settings");
        }
    }
}
