# Red Moon TV

A remote-controlled Android TV app for scheduled backlight levels, warmer colours and low-light viewing. This fork targets the Toshiba 50C350KP / HiSmartTV A4 running Android TV 9. The software filters use Android overlay permission. Hardware controls require compatible vendor bindings and separate checks.

[Download v110 prerelease](https://github.com/cbkii/red-moon-tv/releases/tag/v110) · [A4 setup](docs/A4-VALIDATION.md) · [Automation](docs/TVQUICKACTIONS.md) · [Recovery](#recovery)

![Home with separate backlight and warmth switches, colour, screen dim and Darkroom](docs/screenshots/home.png)

## Start with the remote

Use the D-pad to move, **OK** to select and **Back** to cancel an edit or return Home. Left from the first column reaches the navigation rail. The bright peach control has focus.

1. Install the signed APK for **com.cbkii.redmoontv**. For upgrades, keep the existing app and its data. Debug and TESTING packages have independent settings and permissions.
2. For software warmth, select **Warmth** on Home. Grant “Display over other apps” if prompted. Return and switch warmth on. Set the colour and strength to taste.
3. For hardware backlight, follow the connection and restored probe prompts. Confirm the test only after seeing the change and return on the TV. Repeated-write fades have their own qualification. Leave backlight scheduling off if the panel cannot be qualified.
4. Set **Schedule** times and levels. Select **Save schedule** after editing the phase cards. Warmth options below the cards take effect separately.

### Choose the effect

| Home control | What changes |
| --- | --- |
| Backlight | Runs or pauses the native schedule. Pause keeps the current hardware level. A phase shortcut holds that backlight until the next boundary. |
| Warmth | Runs or stops the warmth schedule. The percentage controls strength. Existing fades can take several minutes. |
| Colour | Sets an approximate 1000–6500 K scale. Lower values reduce the blue contribution of the source image. At 6500 K the warmth tint is transparent. |
| Screen dim | Adds neutral software dimming independently of colour and hardware backlight. Zero removes the dimming. The maximum setting by itself retains about 30% of source contrast. |
| Darkroom | One press overrides the tint with deep red and suppresses green and blue. Press again to reveal the scheduled tint. Screen dim remains independent. |
| Pause filters | Suspends the software effects for the current process and ends native warmth. Resume restores software effects. The backlight schedule is unaffected. |

The app combines software effects in one non-touchable, non-focusable window. Combined opacity is capped at 204/255, leaving at least 20% of the underlying pixel contribution wherever Android blends the window. Actual visibility depends on the TV backlight and content. Colour values are control targets, not measured panel temperatures. No camera, location, frame analysis or decoding changes are required.

## Schedule

![Day, Dusk and Dim settings on the A4](docs/screenshots/schedule.png)

The three columns set Day, Dusk and Dim. Edit backlight, start time, linked warmth and incoming backlight fade together. Left and Right adjust numbers, holding a direction accelerates and OK accepts. Back protects unsaved phase edits. Hardware ranges and transition policy remain enforced.

For independent warmth, turn off **Use brightness phase times** and choose a start, end and strength. A window such as 19:00–06:00 crosses midnight. Start is inclusive and end is exclusive. The warmth fade is separate from hardware fades. Settings survive process restarts. The Direct Boot receivers resume enabled schedules and independent screen effects after boot, subject to Android permissions and TV startup behaviour.

## Advanced

![Advanced controls and native warmth session on the A4](docs/screenshots/advanced.png)

Advanced groups the connection, automation, fade policy, diagnostic report and restoration controls. Pairing for [tvQuickActions](docs/TVQUICKACTIONS.md) is optional. Keep pairing tokens private.

### Native warmth on the A4

**Experimental and opt-in.** With root selected, an active warmth overlay and Darkroom off, choose **Try native warmth for this session**. This removes the scheduled tint and reduces only consumer blue gain. Red, green and offsets stay unchanged. With screen dim at zero, no software filter is needed during the session.

The worker checks the firmware and installed TV libraries. It accepts only the measured neutral TV picture presets and checks ownership before every change. The app records undo information first. The worker requests restoration on disconnect, heartbeat loss or normal exit. The app checks interrupted writes against that record. Ending warmth, leaving the session, pausing filters, entering Darkroom or standby ends the native session. It never auto-enables after a restart.

**Keep the input and picture mode fixed during a session.** A mode switch, power failure or stuck vendor call can prevent immediate restoration. Do not use this feature with a custom calibration. The app cannot guarantee panel-wide colour transformation on this firmware.

### Playback and interruptions

On the A4, v110 ran with native blue gain −3, no filter window and live hardware video layers in Stremio and Kodi. On a paused Stremio frame, changing gain to −5 left the Android capture byte-identical. During testing Android also killed the app twice under memory pressure. Normal settings recovered, but an interruption can still leave a visible gap. See [signed device results](docs/A4-GAIN-AND-FILTERS.md#signed-v110-results).

### Video and blacks

An Android tint can add red to black. Hardware-decoded surfaces can take a different path from controls and subtitles. Native gain avoids adding an overlay colour but its visible effect on video, black levels and HDR needs optical confirmation. A screenshot cannot establish what the physical panel emitted. No fixed masks, secondary colour overlays, forced GPU composition or player patches are used.

## Recovery

- Select **Pause filters** for immediate software relief. Set **Screen dim** to zero and turn off **Darkroom** and **Warmth** for a persistent stop.
- For a gain warning, return to the original input and preset. Select **Advanced → Check and restore original blue gain**. Check the consumer two-point blue gain in TV Settings if needed. Supported sessions start at zero. Restore only a value known to be from the interrupted session. Never reset a picture preset or overwrite a new manual calibration.
- For native backlight, pause scheduling, read the TV and use conditional **Restore saved level** only for the owned session. Keep transfers ownership and discards the saved original.
- Avoid uninstalling or clearing data while recovery is pending. Android may refuse downgrades. A forward-version build of known-good source with the same signing certificate is the safe binary rollback path.

## Development and evidence

Use JDK 11, Android SDK 32 and the checked-in Gradle wrapper. Minimum API is 26. Preserve LF line endings for the native compatibility inputs.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
python3 -m unittest discover -s scripts/ci -p 'test_*.py'
```

- [A4 gain safety and device tests](docs/A4-GAIN-AND-FILTERS.md)
- [Flicker, video composition and the v107 investigation](docs/A4-WARMTH-2026-12-18.md)
- [Startup and continuity](docs/A4-STARTUP-CONTINUITY.md)
- [Build, signing and release gates](docs/RELEASES.md)

The TV app stores schedules, filter options and recovery information locally. Diagnostic reports include device and build details. Review them before sharing. Screenshots show the signed v110 app on the A4.

## Credits and licence

Red Moon TV is derived from [Red Moon](https://github.com/LibreShift/red-moon) by [its contributors](https://github.com/raatmarien/red-moon/graphs/contributors) under [GPL-3.0-or-later](LICENSE.md). Red Moon derives from [Shades](https://github.com/cngu/shades) by [Chris Nguyen](https://github.com/cngu), used under the [MIT licence](https://github.com/cngu/shades/blob/e240edc1df3e6dd319cd475a739570ff8367d7f8/LICENSE).

Original public-domain artwork includes Openclipart’s [full moon](https://openclipart.org/detail/121903/full-moon), [option button](https://openclipart.org/detail/219211/option-button-symbol-minimal-svg-markup), [wolf](https://openclipart.org/detail/20806/wolf-head-howl-1), [phone](https://openclipart.org/detail/213998/nexus-5-flat) and [press button](https://openclipart.org/detail/192689/press-button).
