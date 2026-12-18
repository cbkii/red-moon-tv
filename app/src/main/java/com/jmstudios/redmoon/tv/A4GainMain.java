/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.jmstudios.redmoon.tv;

import android.net.LocalServerSocket;
import android.os.Build;
import android.os.Process;
import android.os.SystemClock;
import java.io.*;
import java.security.MessageDigest;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/** One transient, pipe-bound root session. Only local APK code and measured TV bindings. */
public final class A4GainMain {
    private static final String SETTINGS = "/system/priv-app/TvSettingsPlus/TvSettingsPlus.apk";
    private static final String JNI = "/vendor/lib/libcom_mediatek_twoworlds_tv_jni.so";
    private static void verify(String path, String expected) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(path)) {
            byte[] chunk = new byte[32768];
            for (int n; (n = in.read(chunk)) != -1;) digest.update(chunk, 0, n);
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) hex.append(String.format("%02x", b & 255));
        if (!hex.toString().equals(expected)) throw new IllegalStateException("Vendor identity changed");
    }
    private static void reply(String value) {
        System.out.println("GAIN1 " + value);
        System.out.flush();
    }
    public static void main(String[] args) {
        AtomicLong deadline = new AtomicLong(SystemClock.elapsedRealtime() + 18000L);
        ScheduledExecutorService watchdog = Executors.newSingleThreadScheduledExecutor();
        watchdog.scheduleWithFixedDelay(() -> {
            if (SystemClock.elapsedRealtime() > deadline.get()) Process.killProcess(Process.myPid());
        }, 1, 1, TimeUnit.SECONDS);
        try (LocalServerSocket lock = new LocalServerSocket("com.cbkii.redmoontv.panel-trial.v1")) {
            if (Process.myUid() != 0 || Process.is64Bit() || args.length != 0 ||
                    !WarmthWindowPolicy.FIRMWARE.equals(Build.FINGERPRINT)) throw new IllegalStateException("A4 only");
            verify(SETTINGS, "bd4d3399257ca02b4ef2c3007a0e5e6133d8b4b8f198dab8804221d509587a90");
            verify(JNI, "ad2866188a5f7bfd714bb2c3690bdfeb1b31421589eb935d73238f76cfee159a");
            A4PanelTrial panel = new A4PanelTrial(1);
            int bank = 1;
            if (!panel.measuredContext()) {
                panel = new A4PanelTrial(6);
                bank = 6;
            }
            if (!panel.measuredContext()) throw new IllegalStateException("Unsupported picture bank");
            GainLease lease = new GainLease(panel);
            BlockingQueue<String> commands = new ArrayBlockingQueue<>(2);
            Thread reader = new Thread(() -> {
                try {
                    BufferedReader in = new BufferedReader(new InputStreamReader(System.in, "US-ASCII"));
                    for (String line; (line = in.readLine()) != null;) {
                        if (line.length() > 16 || !commands.offer(line)) break;
                    }
                } catch (IOException ignored) { /* pipe loss */ }
                commands.clear();
                commands.offer("end");
            }, "gain-owner");
            reader.setDaemon(true);
            reader.start();
            reply("ready " + bank);
            boolean owned = false;
            try {
                while (true) {
                    long now = SystemClock.elapsedRealtime();
                    deadline.set(now + 32000L);
                    String line = commands.poll(22, TimeUnit.SECONDS);
                    if (line == null || line.equals("end") || SystemClock.elapsedRealtime() - now > 22000L) break;
                    deadline.set(SystemClock.elapsedRealtime() + 6500L);
                    if (!owned) {
                        if (!line.matches("open " + bank + " -?[0-9]{1,2} -?[0-9]{1,2}")) break;
                        String[] pair = line.split(" ");
                        lease.recover(Integer.parseInt(pair[2]), Integer.parseInt(pair[3]));
                        owned = true;
                        reply("0");
                    } else {
                        if (!line.matches("set -?[0-9]{1,2}")) break;
                        int value = Integer.parseInt(line.substring(4));
                        lease.apply(value);
                        reply(Integer.toString(value));
                    }
                }
            } finally {
                deadline.set(SystemClock.elapsedRealtime() + 7000L);
                if (owned) lease.release();
            }
            reply("closed");
        } catch (Throwable failure) {
            reply("blocked " + failure.getClass().getSimpleName());
        } finally {
            Process.killProcess(Process.myPid());
        }
    }
}
