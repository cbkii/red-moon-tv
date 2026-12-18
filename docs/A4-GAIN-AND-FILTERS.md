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
- The initial Stremio test showed playback state 3 and separate SurfaceViews. The HEVC decoder had already been released. Count this as a restoration test only. With the Red Moon overlay absent, mode 6 read R/G/B 0/0/−5 and backlight 70. The corrected worker restored zero after pipe loss and independently after heartbeat timeout. The regular warmth schedule returned to 15%.

The previous v107 Kodi, seek and aspect-ratio tests are historical. A successful getter, a composited image or the absence of an overlay cannot establish a physical panel response, DRM behaviour or the quality of near-black gradations. Further acceptance requires optical comparison on the same frame, including controls and subtitles, true letterbox and pillarbox samples, protected playback and changing SDR/HDR modes. The [full acceptance record](A4-ACCEPTANCE.json) must not be marked passed on this evidence.

## Signed candidate and process loss

The v109 candidate (source `c1f34ecc94d3acedcf0d1a0d82803e2b2d0b1c75`, APK SHA-256 `042c19764bf244d897f2398939c782262964bb706a77b0f062e4492cc3c1b92d`) provided the initial README captures. With the Stremio session open the app selected blue −3 for Day and removed the 15% software tint. Killing its worker at 14:31:24 resulted in a recovery attempt, overlay reattachment at 14:31:30 and independent blue readback of 0 at 14:31:33. Killing the main process at 14:32:31 independently produced 0 and a new process with 15% warmth at 14:32:36. Backlight read 70 in both cases.

There is also direct evidence of an involuntary interruption. At 14:28:40 the kernel low-memory killer selected the v108 app process with the Stremio session open. Android scheduled a restart about 21 seconds later. A diagnostics query reached a new process at 14:28:54 and its window reattached at 14:28:54.947. This explains one loss of software warmth independently of schedule reconciliation. Recovery still permits a visible gap if Android kills the process.

## Signed v110 results

[Public prerelease](https://github.com/cbkii/red-moon-tv/releases/tag/v110) from source `2cf927dcdd73d6dea354f91d883a7cdb345a0259`, build `50219113849-1`. The signed APK and installed base both hashed to `9974b72ed1f4b84e2b851350dc593aaca3bedc61c62149972033dcfa597d798e`. UID 10080, original installation date, signer and the backlight qualification digest were preserved. Of 26 tracked preferences only the last native read source changed. The README captures now show this exact release.

**Playback evidence.** A player can report state 3 while Android has released its hardware decoder. Leaving the player and returning reproduced that state. The central 800×400 region of an early paused capture was uniformly black. The A4 tests below required a live decoder in `dumpsys media.resource_manager` and a 1280×720 Device layer in `dumpsys SurfaceFlinger`. Starting native warmth before reopening the same stream allowed both checks to pass.

- Stremio played The Amazing Race S39E09 with OMX.MS.HEVC.Decoder. Mode 6 read 0/0/−3 with backlight 70 and no software window. At position 1,266,144 ms, a temporary change to 25% produced 0/0/−5. Both paused captures contained picture detail and hashed to `bb781d17cfa3836bee88c14c21f80783d3cd1d0d4f4ee86c205350802cbfb54e`. A transform after capture and a no-op remain indistinguishable.
- Kodi used OMX.MS.AVC.Decoder and CRendererMediaCodecSurface with a 55-second AVC clip containing embedded letterbox and pillarbox changes and a SubRip track. The renderer initialised libass. The first run had software warmth at 15%. The second run had no software window and blue −3 before and after a pause and a logged 10,000 ms seek. Manual stop restored blue 0 and software warmth 15%.
- Remote key events exercised Home, Schedule, Advanced, Pause, Resume and Darkroom. Darkroom changed the single window alpha from 29 to 201 and back. A seven-second software warmth transition from 15% to 25% sampled 17, 20, 22, 24 and 25 before returning to schedule. These checks used the original linked schedule without changing its phase times.

**Resource pressure.** Between 14:45:40 and 14:57:10 the first trace obtained 45 service samples, ten distinct nonzero minute checks and one gap during process loss. The first level was pending. All 44 available backlight levels were 70, with zero reported backlight writes or errors. The kernel low-memory killer selected the app at 14:53:01 and 14:53:37 while the stream was paused during testing. A provider request brought up the first replacement. Its recovery blocked the tint until restoration, then reattached at 14:53:10. A second replacement recovered after the next loss. A host attempt to confirm the end of the override timed out. Subsequent checks found no override, RGB 0/0/0, backlight 70 and scheduled warmth 15%. No forced worker kill was needed in this run.

At Kodi start one PSS sample showed 25,009 KiB for the app, 27,020 KiB for the optional gain worker and 11,827 KiB for the backlight worker. These are snapshots. The extra process has a real memory cost. Neither uninterrupted warmth under memory pressure nor regression-free performance is established. The OS can delay foreground service restarts, and a minute check in a dead process cannot run.
