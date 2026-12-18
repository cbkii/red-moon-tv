/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.jmstudios.redmoon.tv;

import android.net.LocalServerSocket;
import android.os.Build;
import android.os.Process;
import android.os.SystemClock;
import dalvik.system.PathClassLoader;
import java.lang.reflect.Method;

/** Root shell qualification entry point. No Android component, install hook or background daemon. */
public final class A4PanelTrial implements PanelGainTrial.Panel, GainLease.Bank {
    final int mode;
    private final Method getter, range, input, setter;

    private A4PanelTrial() throws Exception { this(false); }
    A4PanelTrial(boolean detect) throws Exception {
        Class<?> api = Class.forName("com.mediatek.twoworlds.tv.TVNative", true,
            new PathClassLoader("/system/priv-app/TvSettingsPlus/TvSettingsPlus.apk",
                "/vendor/lib:/system/lib", ClassLoader.getSystemClassLoader()));
        getter = api.getDeclaredMethod("getConfigValue_native", int.class, String.class);
        range = api.getDeclaredMethod("getMinMaxConfigValue_native", int.class, String.class);
        input = api.getDeclaredMethod("getCurrentInputSourceName_native");
        setter = api.getDeclaredMethod("setConfigValue_native", int.class, String.class, int.class, int.class);
        getter.setAccessible(true); range.setAccessible(true);
        input.setAccessible(true); setter.setAccessible(true);
        // A second PathClassLoader cannot own the already-loaded TV JNI library.
        mode = detect ? get("g_video__picture_mode") : 6;
        if (mode != 1 && mode != 6) throw new IllegalStateException("Unknown bank");
    }

    private int get(String key) throws Exception { return (int) getter.invoke(null, -1, key); }
    public int read() throws Exception { return get(PanelGainTrial.BLUE); }
    public boolean measuredContext() throws Exception {
        int packed = (int) range.invoke(null, -1, PanelGainTrial.BLUE);
        return (short) packed == -25 && (short) (packed >>> 16) == 25 &&
            "TV".equals(input.invoke(null)) && get("g_video__picture_mode") == mode &&
            get("g_consumer_disp__hdr_flag") == 0 && get("g_consumer_video__color_temperature") == (mode == 1 ? 2 : 0) &&
            get("g_consumer_video__wb_2points_gain_r") == 0 &&
            get("g_consumer_video__wb_2points_gain_g") == 0;
    }
    public int readChecked() throws Exception {
        if (!measuredContext()) throw new IllegalStateException("Different picture bank");
        int blue = read();
        if (!measuredContext()) throw new IllegalStateException("Unstable picture bank");
        return blue;
    }
    public void compareAndSet(int expected, int value) throws Exception {
        GainLease.check(expected);
        GainLease.check(value);
        if (readChecked() != expected || read() != expected) throw new IllegalStateException("Lost gain ownership");
        if ((int) setter.invoke(null, -1, PanelGainTrial.BLUE, value, 3) != 0)
            throw new IllegalStateException("Setter rejected");
    }
    public int set(int value) throws Exception {
        if ((value != 0 && value != PanelGainTrial.TARGET) || !measuredContext() ||
                read() != (value == 0 ? PanelGainTrial.TARGET : 0)) {
            throw new IllegalStateException("Unsafe target or changed picture bank");
        }
        return (int) setter.invoke(null, -1, PanelGainTrial.BLUE, value, 3);
    }
    private static void report(String message) {
        System.out.println(System.currentTimeMillis() + " " + message);
        System.out.flush();
    }
    public static void main(String[] args) {
        try (LocalServerSocket lease = new LocalServerSocket("com.cbkii.redmoontv.panel-trial.v1")) {
            if (Process.myUid() != 0 || Process.is64Bit() ||
                    !WarmthWindowPolicy.FIRMWARE.equals(Build.FINGERPRINT) || args.length != 1)
                throw new IllegalStateException("A4 root shell only");
            A4PanelTrial panel = new A4PanelTrial();
            report("ready context=" + panel.measuredContext() + " blue=" + panel.read());
            if ("trial".equals(args[0])) {
                // Require a fresh go-ahead after JNI loading. EOF, cancellation or the
                // on-device deadline ends the observation even if the host disappears.
                Thread owner = new Thread(() -> {
                    try { System.in.read(); } catch (Exception ignored) { /* disconnected */ }
                });
                owner.setDaemon(true);
                if (System.in.read() != 'Y') return;
                owner.start();
                PanelGainTrial.run(panel, () -> {
                    report("confirmed blue=-20");
                    long end = SystemClock.elapsedRealtime() + 12000L;
                    while (owner.isAlive() && SystemClock.elapsedRealtime() < end) owner.join(200L);
                });
                report("restored blue=0");
            }
        } catch (Throwable failed) {
            report("failed " + failed);
        } finally {
            // Native TV bindings may keep vendor threads alive after main returns.
            Process.killProcess(Process.myPid());
        }
    }
}
