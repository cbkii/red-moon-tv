# A4 native warmth and TV controls

Field work on the Toshiba 50C350KP / HiSmartTV A4, API 28, 18 December 2026 AEDT. This complements the [v107 investigation](A4-WARMTH-2026-12-18.md). The baseline was the installed signed v107 package, SHA-256 `8a203f47400f283fb8403d088250c0bce353d650033c512bad3404790ab4945a`. The live Day warmth had changed from 2% to 15%. The upgrade kept that choice, the 888-second warmth fade, 70/25/1 backlight, 15/20/30 warmth, automation and existing native qualifications.

## Output selection

The TV applies settings separately to different picture presets. A change from the launcher to a hardware-decoded stream changed the active preset without a picture-menu action. The two measured combinations are deliberately narrow.

| Input | Picture mode | Raw HDR flag | Temperature | Original R/G/B | Signed gain range |
| --- | ---: | ---: | ---: | --- | --- |
| TV | 1 | 0 | 2 | 0 / 0 / 0 | −25 to 25 |
| TV | 6 | 0 | 0 | 0 / 0 / 0 | −25 to 25 |

A raw vendor flag of zero does not identify a video format. No other input, mode or calibration is qualified. The installed consumer menu uses the native integer setter with input −1 and update 3. Update 4 and 5 are value conversion calls. No verified volatile or transactional RGB setter was found. Firmware and both installed binary hashes are checked before loading JNI.

The session uses one blue adjustment between 0 and −20. It never writes red, green, offsets or factory values. A single channel limits the partial-update failure cases. Temperature and strength scale the amount. The native route cannot reproduce arbitrary Kelvin values or Darkroom red. It removes warmth blending instead of applying the same adjustment twice. Independent neutral dimming can still be enabled. Darkroom supersedes scheduled tint and ends a native session.

## Ownership and interruption

1. The user explicitly starts a session from Advanced, with root already selected. A single-device socket also excludes the older fixed diagnostic. The transient worker uses the installed APK and an anonymous pipe. No boot script, root daemon, developer option or SELinux change is installed.
2. The client commits mode, prior gain and proposed gain to a dedicated device-protected undo preference before each changed target. The worker checks the bank and expected current value, writes only a changed target and checks readback. It never writes for an unchanged heartbeat. Confirmed values replace the pending pair.
3. The client sends a heartbeat after eight seconds of inactivity. EOF or a 22-second heartbeat timeout requests conditional restoration. A separate deadline terminates a stuck native call. A killed worker cannot execute its cleanup. The client can reopen the journal for a restore-only handshake. A subsequent main-process start also checks pending recovery. Starting the app does not select a new native session.
4. Restore accepts only the recorded bank and the pending or confirmed value. Zero is already restored. A different calibration or bank blocks a write. Return to the original input and mode and select the recovery control in Advanced. Inspect the two-point blue gain manually if restoration remains unconfirmed. Do not overwrite a manual change.
5. Power loss, a hung setter, an input change between the last check and the setter, or a manual edit identical to an owned value cannot be distinguished perfectly. This is why native mode is opt-in and session-scoped. It cannot guarantee instant restoration in every interruption.

## Software controls

The colour scale is approximate. A legacy slider maps from 500 + 30 × setting to at least 1000 K. Changing colour stores the TV-specific value independently of the old slider. At 6500 K the scheduled tint disappears. In the software path the source blue contribution decreases monotonically as the slider moves warmer. Applying a source-over tint can raise the black floor. Darkroom replaces the tint with a deep red source rather than stacking on top. Software dimming contributes neutral black. Independent effects share a single window with an opacity ceiling of 204/255. Their service is active only while needed, including when warmth and native backlight are both disabled.

The software settings use device-protected storage. The original warmth schedule, Direct Boot path, manual overrides, backlight journal and qualification inputs remain in place. The software-only receiver handles locked boot, normal boot and package replacement. The quick pause is in memory. Automatic native gain activation is never persisted.

## A4 observations

- In mode 1 the guarded worker set blue to −3, confirmed no change on a duplicate command, and restored 0 on EOF. With blue at −5 the client withheld its heartbeat and an independent read found 0 after the timeout. Red and green remained 0 and native backlight 70.
- The isolated TV build ran software dimming at 4% with both schedules disabled. It reported alpha 7. Darkroom alone reported 201 and the combined layer 202. Killing PID 15972 produced a new PID 16343 with both preferences and alpha 202 intact. WindowManager reported NOT_FOCUSABLE, NOT_TOUCHABLE and a 320×180 scaled surface on the 1920×1080 screen.
- Remote key events opened Schedule, moved to the Dusk warmth value, entered its editor, changed 20 to 21 and returned to that same control. Back offered to discard the draft. This was a test-package edit only.
- The first signed candidate detected the second mode through a second class loader. Android refused a second owner of the same JNI library and no gain was written. The corrected worker uses the original binding for detection and subsequent checks.
- During The Amazing Race on Stremio, Android reported OMX.MS.HEVC.Decoder, playback state 3 and separate SurfaceViews. With the Red Moon overlay absent, mode 6 read R/G/B 0/0/−5 and backlight 70. The corrected worker restored zero after pipe loss and independently after heartbeat timeout. The regular warmth schedule returned to 15%.

The previous v107 Kodi, seek and aspect-ratio tests are historical. A successful getter, a composited image or the absence of an overlay cannot establish a physical panel response, DRM behaviour or the quality of near-black gradations. Further acceptance requires optical comparison on the same frame, including controls and subtitles, true letterbox and pillarbox samples, protected playback and changing SDR/HDR modes. The [full acceptance record](A4-ACCEPTANCE.json) must not be marked passed on this evidence.

## Signed candidate and process loss

The v109 candidate (source `c1f34ecc94d3acedcf0d1a0d82803e2b2d0b1c75`, APK SHA-256 `042c19764bf244d897f2398939c782262964bb706a77b0f062e4492cc3c1b92d`) provided the README captures. During playback the app selected blue −3 for Day and removed the 15% software tint. Killing its worker at 14:31:24 resulted in a recovery attempt, overlay reattachment at 14:31:30 and independent blue readback of 0 at 14:31:33. Killing the main process at 14:32:31 independently produced 0 and a new process with 15% warmth at 14:32:36. Backlight read 70 in both cases.

There is also direct evidence of an involuntary interruption. At 14:28:40 the kernel low-memory killer selected the v108 app process during Stremio playback. Android scheduled a restart about 21 seconds later. A diagnostics query reached a new process at 14:28:54 and its window reattached at 14:28:54.947. This explains one loss of software warmth independently of schedule reconciliation. Recovery still permits a visible gap if Android kills the process.
