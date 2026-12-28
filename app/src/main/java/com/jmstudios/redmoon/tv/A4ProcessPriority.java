/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.jmstudios.redmoon.tv;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.FileReader;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

/** Optional A4 experiment. Only the current app process, only during a root lease.
 * Keep the same proc descriptor for undo so PID reuse cannot redirect cleanup. */
final class A4ProcessPriority implements Closeable {
    private static final int FOREGROUND_SERVICE = 200, TRIAL = 99;
    interface Adjustment extends Closeable {
        int read() throws IOException;
        void write(int value) throws IOException;
    }
    private Adjustment adjustment;
    private boolean changed;
    private boolean retired;

    A4ProcessPriority(Adjustment adjustment) { this.adjustment = adjustment; }

    static A4ProcessPriority open(String pid, String packageName, String apk) {
        if (!pid.matches("[1-9][0-9]{0,6}") || apk == null ||
                !apk.startsWith("/data/app/" + packageName + "-") || !apk.endsWith("/base.apk")) return null;
        String base = "/proc/" + pid;
        try {
            RandomAccessFile file = new RandomAccessFile(base + "/oom_score_adj", "rw");
            boolean verified = false;
            try {
                try (FileReader name = new FileReader(base + "/cmdline")) {
                    for (int i = 0; i < packageName.length(); i++)
                        if (name.read() != packageName.charAt(i)) return null;
                    if (name.read() != 0) return null;
                }
                try (BufferedReader maps = new BufferedReader(new FileReader(base + "/maps"))) {
                    String line;
                    while ((line = maps.readLine()) != null) {
                        if (line.endsWith(" " + apk)) { verified = true; break; }
                    }
                }
                if (!verified) return null;
                return new A4ProcessPriority(new Adjustment() {
                    public int read() throws IOException {
                        file.seek(0);
                        byte[] bytes = new byte[12];
                        int count = file.read(bytes);
                        if (count <= 0) throw new IOException("Missing process score");
                        return Integer.parseInt(new String(bytes, 0, count, StandardCharsets.US_ASCII).trim());
                    }
                    public void write(int value) throws IOException {
                        file.seek(0);
                        file.write((value + "\n").getBytes(StandardCharsets.US_ASCII));
                    }
                    public void close() throws IOException { file.close(); }
                });
            } finally {
                if (!verified) file.close();
            }
        } catch (IOException | RuntimeException unavailable) {
            return null;
        }
    }

    // A visible activity can temporarily have a better score. Wait for an
    // existing read instead of polling. Never fight Android over a new score.
    void onRead() {
        if (retired) return;
        try {
            if (adjustment.read() != FOREGROUND_SERVICE) return;
            retired = true;
            adjustment.write(TRIAL);
            changed = true;
        } catch (IOException | RuntimeException unavailable) { retired = true; }
    }

    @Override public void close() {
        if (adjustment == null) return;
        retired = true;
        try {
            if (changed && adjustment.read() == TRIAL) adjustment.write(FOREGROUND_SERVICE);
        } catch (IOException | RuntimeException gone) {
            // The owning PID may have died. Never reopen a numeric PID for undo.
        } finally {
            try { adjustment.close(); } catch (IOException | RuntimeException ignored) { }
            adjustment = null;
        }
    }
}
