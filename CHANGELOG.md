# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.14.1] - 2026-12-25

### Fixed
- **AI coach chat proposals during a steady-state aerobic phase were silently dropped**: when the model answered with `confirm=true` (e.g. "要插 1 分钟走步吗？" / "目标降两成？"), the confirmation preview had no aerobic branch, so no confirm buttons appeared and the adjustment was never applied. The preview now lists aerobic target / extend / walk / finish changes, and confirming applies them (finish still only opens the user choice card). Creating that finish choice card is now counted as an applied adjustment instead of showing "未执行".
- **Aerobic ceiling lowered via chat was not saved with the session**: `aerobic_ceiling_drop` is now handled as a session-wide policy change (bumps the plan revision, updates the saved zone snapshot, recorded in the adjustment history).
- **AI hard round could be cut short when an extension was rejected**: at the "有效时间没跟上" (lagging) checkpoint, an `extend` reply that could not be granted (last round / extend count used up / budget gone / stale HR) was converted to `finish` and ended the round at the target time; it now degrades to `hold` so the round runs to its cap. A rejected extension in the AI callback likewise keeps the current target instead of ending the round early.
- **AI single-step shorten ignored the configured adjustment limit**: `shorten` was capped at 15 s in the prompt, parser and engine; it now uses the user's "高强度：追加 / 提前收" limit (still bounded by 25 % of the phase).
- **Aerobic offer card could have no "keep going" option**: when the HR reading was momentarily stale or a walk break was running at the target checkpoint, the card only offered "结束本次". The "再练 N 分钟" option is now shown whenever there is room; choosing it re-checks freshness / walking and keeps the card open with a reason if not yet possible.
- **Smart mode aerobic row showed the AI target percentage** instead of the smart-mode "达标线" percentage; smart-mode recovery row and notification said "最长" for the countdown (now "剩余").
- **Next-phase preview ignored session adjustments**: the next hard round now shows the scaled target and the next recovery the scaled cap (including `target_scale_pct` / `recovery_pct` from the AI coach).
- **Home preview for short intervals**: AI follow preview now states that ≤60 s hard phases are timed by the template instead of showing a target percentage that the engine does not use.
- **Continue-after-plan now resumes immediately** even if the last phase was finished while paused.

## [1.14.0] - 2026-12-25

### Added
- **"本次训练计划已完成" prompt in every mode (standard / smart / AI)**: when the last phase finishes, the app no longer saves and leaves on its own. It stops the clock and asks the user to choose **结束并保存** or **继续锻炼**. Continuing appends one more HIIT round (same hard + recovery as the last round), 5 minutes of aerobic, or 5 minutes of the last phase, and the prompt appears again when that extra segment ends. Reaching the aerobic cap still creates the 结束本段 / 继续练 choice card first.
- **AI coach chat prompts now branch on training type**: the in-workout coach prompt is built separately for steady-state aerobic, HIIT interval (hard / recovery), warm-up / cool-down in a HIIT plan, and warm-up / cool-down in a pure aerobic plan; the data block only contains the fields of the current type (no HIIT thresholds / rounds / budget during aerobic, no aerobic fields during HIIT), and the aerobic prompt states that `finish_current` only opens a user choice card. The post-workout analysis / recent-summary prompts and the global coach system prompt also read the session's training type (HIIT / steady-state aerobic / mixed) instead of calling everything HIIT; local-history tool descriptions were updated to match.
- AI follow quick chips and the empty chat hint now follow the current phase (aerobic phase in a mixed plan no longer offers "再加一轮").

### Fixed
- **Configured AI-follow values were silently overridden**: the effective HR threshold no longer drops to a hidden 80 % for phases shorter than 2 minutes, the initial target no longer drops to 70 % on the first hard round or 75 % on short intervals, and the threshold bounds now follow the user's own red zone instead of a fixed 80–95 % window. A threshold or target set to e.g. 95 % is now used exactly as set (clamped only into the user's red zone).
- **Hidden 95 % trigger in the proactive coach check-in**: the "心率已到上限" check-in now fires at the user's (or AI-lowered) ceiling instead of also firing at a hard-coded 95 % HRmax.
- **Local safety cut now respects a higher user ceiling**: the 5-second peak guard uses 97 % HRmax, or the user's red-zone ceiling when it is set higher than 97 %.

## [1.13.4] - 2026-12-23

### Added
- **One-shot AI summary on the ECG detail page** ("AI 总结一下"): sends the raw-data payload (local metrics + first 20 s of the waveform decimated to ~65 Hz + beat-to-beat RR intervals) and stores a short title / conclusion / bullet points on the record; can be re-run with "重新总结".
- **ECG history records can now be deleted**: "删除" on each record card in the history list and in the detail page top bar, with a confirmation dialog; removes the raw waveform file, metadata and stored AI summary from the phone.

### Changed
- **"问 AI 教练" now sends the raw ECG data instead of metrics only**: the first message in the AI coach conversation includes the local metrics, the first 20 s of the point-by-point waveform (µV, ~65 Hz decimation) and the beat-to-beat RR intervals (up to 600), so the model can actually analyse rhythm and waveform shape. The full 130 Hz file still stays on the phone; the confirm dialog and system prompt were updated to match.
- ECG screens now note that the ECG feature only supports the Polar H10 chest strap ("仅支持 博能 Polar H10").

### Documentation
- README redesigned with the 1.13.4 UI screenshots (`docs/screenshots/`), an illustrated showcase page (`docs/index.html`) and a device-compatibility section: regular heart-rate training works with any standard BLE heart-rate device (Heart Rate Service `0x180D`) — heart-rate straps as well as watches / bands that broadcast heart rate; only ECG requires the Polar H10.

## [1.13.3] - 2026-12-23

### Fixed
- **Live ECG screen flickered between values and "等待信号" / "--"**: the ticker only computed the live analysis every 5th tick and overwrote bpm / RR / signal quality with null on the ticks in between. The analysis is now cached between runs (every ~300 ms), values are held for up to 4 s while the window is momentarily unreliable, and the waveform uses a smoothed vertical scale instead of re-scaling to each window's peak, so the trace and numbers no longer jump.
- Live waveform updates at ~20 fps for smoother scrolling.

### Changed
- **ECG AI interpretation now happens in the AI coach as a conversation**: the ECG detail page no longer runs a one-shot interpretation card. Tapping "问 AI 教练" opens the AI coach chat with the record's local metrics (time, duration, sampling, signal quality, noise/irregular ratios, HR, RMSSD/SDNN) as the first message, and the user can keep asking follow-up questions in the same conversation. Raw waveforms are still never uploaded; the AI system prompt now includes ECG guidance (single-lead, not a medical diagnosis, advise seeing a doctor for symptoms).
- ECG record list no longer shows the old per-record AI status / "已解读" filter (interpretation lives in AI coach conversations now).

## [1.13.2] - 2026-12-23

### Fixed
- **ECG start failed with "参数错误" (status 5)**: the H10 only advertises sample rate (130) and resolution (14) in its ECG settings response, and rejects a start command that also carries range or channel entries. The start command now serializes only the settings entries the device actually advertised (matching Polar's SDK `maxSettings()` behavior); the fallback command is the known-good `02 00 00 01 82 00 01 01 0E 00`.
- H10 acknowledges the start write after ~1.4 s, so the CP write watchdog (now 4 s) no longer fires early; the settings / start command timeouts were raised to 3 s / 4 s.
- A CP write rejected by the Android GATT stack while another operation is finishing (e.g. right after connecting) is now retried up to 10 times at 150 ms instead of failing the start immediately.

## [1.13.1] - 2026-12-23

### Fixed
- **ECG stream always timed out**: the H10 PMD Control Point is an indicate-only characteristic, but the app wrote the notification CCCD value (0x0100) to it, so control-point responses (settings / start replies) never arrived. The CCCD value is now chosen from the characteristic properties (indication for PMD CP, notification for HR and PMD Data), and the stream starts as expected.
- **Entering ECG while already connected could trigger a reconnect**: `tryAutoReconnect()` is now a no-op when a connection is already established or in progress, instead of opening a second GATT connection and replacing the live one.
- Request a larger ATT MTU (232) right after connecting (with a discovery fallback timer) so H10 PMD frames are not fragmented at 130 Hz.
- Added a CP write watchdog so a lost `onCharacteristicWrite` callback can no longer leave the PMD command queue stuck and every retry timing out.
- The ECG screen now auto-starts the stream when the strap finishes connecting while the page is open, shows "正在启动心电数据流…" while starting, and offers "重新连接心率带" when the connected strap has no usable PMD service.

### Added
- **Sensor debug log** (更多功能 → 传感器调试日志) is now functional: it records BLE connection events, characteristic properties, CCCD writes, PMD control commands/responses (hex) and ECG data frame counts in memory, with copy and clear actions.

## [1.13.0] - 2026-12-23

### Added
- **More features page** (top bar "更多" on the home screen): experimental features live here instead of cluttering the training flow.
- **ECG (experimental)** for Polar H10: connects to the Polar PMD private GATT service (control point + data notifications), queries the H10 ECG measurement settings (130 Hz, 14-bit, ±20000 µV, 1 channel), starts the online ECG stream, and records the raw waveform locally as 16-bit little-endian µV samples in `filesDir/ecg/` with metadata in Room (database v10).
- Live ECG screen with real-time waveform, contact/signal quality, current HR and RR interval; recording supports pause/resume, keeps running in the background via a foreground service with a persistent notification, auto-stops at 10 minutes, and ignores recordings shorter than 2 seconds.
- Local ECG analysis: baseline removal, derivative-energy R-peak detection with multi-threshold refinement, RR filtering, average/min/max HR, RMSSD, SDNN, noise ratio, irregular-rhythm ratio and signal quality (GOOD/FAIR/POOR).
- ECG record list (7-day and interpreted filters, waveform thumbnails), detail screen with 10-second scrollable waveform and whole-record envelope, CSV export, and optional AI interpretation that sends only locally extracted metrics to DeepSeek and stores the returned title/summary/basis.
- Placeholder entries for planned experimental features (resonant breathing, post-workout HRR, resting HR measurement) and sensor debug log, each showing a "still in planning" notice.
- Unit tests for the PMD protocol layer (commands, settings TLV, control responses, ECG frame decoding) and the ECG analysis pipeline.

### Notes
- Single-lead ECG is for training and recovery reference only and is not a medical diagnosis. The H10 PMD ECG stream has been implemented against Polar's official protocol documentation and SDK sources; real-device verification on a Polar H10 is still pending.

## [1.12.2] - 2026-12-23

### Added
- Aerobic AI checkpoints now present an explicit choice card when the effective target is reached (or when the coach suggests an early finish): the AI/local rule gives its judgement and two options, e.g. extend to a new target / end here, or end this workout / continue a few more minutes. Extension and finishing only apply after the user taps a button.

### Fixed
- The AI follow "初始目标" setting now also controls the aerobic effective target (e.g. 80% → 90%), including the target display, extension scaling and previews; previously aerobic always used a hardcoded 80%. Fixed-duration mode still uses the template duration.

## [1.12.1] - 2026-12-23

### Added
- AI follow checkpoints for long-interval blocks now include recent completed rounds and the remaining plan in the same request, so the AI can judge a cross-round trend and adjust unstarted rounds of the current block.
- Optional `remaining_plan` in the checkpoint response: add/remove unstarted rounds, or adjust the target, intensity band or recovery cap for unstarted rounds of that block. Target/intensity/recovery changes are stored on those phases only and do not rewrite the session-wide policy.

### Changed
- Cross-round evaluation runs once per round on long-interval blocks (all hard phases over 60 s) from the second completed round onward, sharing the existing checkpoint busy/deduplication rules; two rounds are the minimum context, not a local trigger threshold.
- A remaining-plan change is applied atomically with the current-phase action using the latest snapshot; current-phase extension and added rounds share the existing hard-work budget, and a clipped combination that cannot keep its intent is not applied.
- Removing all remaining rounds without later content is rejected instead of silently ending the workout; early finish still needs confirmation.

## [1.12.0] - 2026-12-22

### Added
- AI aerobic cruise with trend-aware guidance, optional fixed time, and local high-HR protection; effective-time training remains the default.
- Per-bout HR and 30/60-second recovery review, with curves aligned at work or recovery start, comparing this workout or a previous matching record.
- Optional bounded opening warm-up and local-only recovery baseline from at least three matching sessions.

### Changed
- AI short intervals (up to 60 seconds) use template timing without chasing an effective-time target; the safety guard and future-round edits still apply.
- Round adjustment feedback reflects the actual block and the tail rounds removed; the original round and hard-work budgets remain in place.

## [1.11.2] - 2026-12-22

### Fixed
- A late heart-rate packet no longer resets the high-heart-rate guard or recovery progress while the latest qualifying reading is still fresh. Missing packets never count toward either threshold; a non-qualifying reading, signal loss, or workout pause resets progress.

## [1.11.1] - 2026-12-22

### Fixed
- Heart rate no longer flickers between valid and "signal interrupted" once per second: a timer second without a new packet keeps the still-fresh reading for display/zone status and only skips effective/recovery/safety accumulation.
- Home screen "waiting for heart rate" no longer flashes right after each packet because its 1 s tick could be behind the packet timestamp.

## [1.11.0] - 2026-12-22

### Added
- Interrupted-workout draft: finished phases are checkpointed during a workout; after a process kill the app offers to save them as an interrupted record or discard them (no auto-resume, no HR curve in the draft).
- TCX and CSV export on the session detail screen.
- History filters (7/30 days, mode) and a 7-day summary card.
- Template duplication; unsaved-changes confirmation when leaving the template editor.
- Phase outcome details on the record page (target / time-up / early finish / safety cut / skipped, effective zone range, effective vs target seconds).

### Changed
- AI follow default target scale restored to 100%; AI can still add/remove unstarted rounds via chat (up to 5 per request, +100% per session, total hard time ≤ 200%).
- BLE heart-rate freshness (3 s window, one packet credited per second) is owned by the workout session; stale or missing readings stop in-zone/recovery accumulation and show "signal interrupted".
- Aerobic hard cap is enforced locally regardless of pending AI checkpoints or confirmation cards; offline near-cap no longer ends early.
- AI requests and confirmation cards are bound to pause/phase/plan revisions; delayed replies are dropped and re-validated before applying.
- Room saves use one transaction; a failed save keeps the draft and offers retry or explicit discard.
- Completion statuses distinguish target met, time up, early finish, safety cut and skipped; completed rounds require all planned phases of that round; AI hard-work denominator includes unexecuted phases.
- Local data/auto-summary switches for AI chat default to off, with clearer send-boundary notes.
- Template editor and importer share one validator (repeat 1–60, total 3–180 min) with explicit save errors.

### Fixed
- High-HR safety guard counts consecutive fresh readings instead of a historical peak.
- AI `shorten_recovery` only lowers the recovery cap and can no longer skip the local heart-rate-drop check.
- Unknown AI actions or extend/walk replies missing `add_seconds` are rejected instead of being clamped into adjustments.
- Legacy sessions with zero duration are backfilled on migration and no longer hidden from history.
- Foreground service no longer restarts with a fake "workout running" notification after process death.
- Home screen distinguishes "connected" from "receiving heart rate"; max-HR test requires a fresh reading; notification-permission denial shows a return-to-workout explanation.

## [Unreleased]

### Added
- (Placeholder for next features)

### Changed
- (Placeholder for changes)

### Fixed
- (Placeholder for fixes)

## [0.9.0] - 2026-11-16

### Added
- Status-bar notification during a workout: current zone and remaining time, plus phase name, bpm and the next phase. Tapping it returns to the app.
- Heads-up alert on every phase change (also on Skip / Exit Block) showing the new phase, its target zone and duration, and what comes next.
- Heads-up alert when the heart rate leaves the target zone (too high / too low).

### Changed
- Pressing Back or "End" during a workout now asks for confirmation instead of ending the workout immediately, so an accidental press no longer discards the session.

## [0.8.2] - 2026-07-14

### Fixed
- Workout timer no longer stops when the app is moved to the background (e.g. while watching Netflix). An active workout now runs in a foreground service with a wake lock, so phase transitions, vibration feedback and out-of-zone alerts keep working with the screen off or another app in front.
- Phase countdown is now wall-clock based: if the process is briefly throttled, the elapsed time is caught up instead of lost.

## [0.8.1] - 2026-06-22

### Changed
- HR zone seed calculation switched from Karvonen (HRR-based) to straight HRmax percentages: Recovery 50–60%, Endurance 60–70%, Tempo 70–80%, Threshold 80–90%, Peak 90–100%
- Zone seed dialog no longer requires resting HR — only Max HR is needed
- "Karvonen" button on the HR Zones screen relabelled to "% HRmax"

## [0.8.0] - 2026-06-22

### Added
- App remembers the last connected H10 and auto-reconnects on startup — no manual scan needed if the strap was connected before (F-1.3)
- Reconnect status banner shown during active workouts when the sensor connection drops and is being recovered (F-1.4)
- Battery level of the H10 displayed on the monitor screen when available via BLE Battery Service (0x180F) (F-1.5)
- Phase/block reordering in the template builder via up/down arrow buttons (F-3.3)
- Template duplication from the template list — creates a copy with "(copy)" appended to the name (F-3.4)
- TCX export for past workout sessions: "Export TCX" button on the session detail screen shares a standard TCX file with heart rate time series (F-5.4)

## [0.7.2] - 2026-06-22

### Changed
- Project renamed from "Polar Phases" to "Polar Bear" (branding refresh aligning with Polar Beat naming convention)
- Package name changed from `dev.bri.polarphases` to `dev.bri.polarbear`
- App class renamed from `PolarPhasesApp` to `PolarBearApp`
- All theme and resource references updated accordingly

## [0.7.0] - 2026-06-21

### Added
- Workout sessions are saved locally on completion or early exit: date, template name, HR time series, and phase sequence (F-5.1)
- Zone definitions are frozen as an immutable snapshot at save time — editing zones after a session never alters its historical record (F-2.4, F-2.5)
- Early exits are noted in the record; repeat blocks that were exited before all reps completed show "X of Y repetitions completed" in the session detail view (F-5.5)
- Workout history list accessible via "History" button on the Templates screen, showing all past sessions with date, duration, phase count, and early-exit indicator (F-5.2)
- Session detail view with a zone-colored HR graph (time vs. BPM, zone bands as background) and zone legend (F-5.3)
- Room database migrated from version 3 to 4: adds `workout_sessions`, `zone_snapshots`, `hr_samples`, and `session_phase_records` tables with cascade-delete foreign keys

## [0.6.0] - 2026-06-21

### Added
- Workout overview sheet: tap "Overview" in the top bar at any time during a workout to see your position in the full plan (F-4.9)
- Overall time-based progress bar in the overview showing elapsed vs. total planned duration, independent of phase/block structure (F-4.9a)
- Chronological phase list in the overview with status indicators — ▶ active, ✓ done, ○ pending — and zone color dots (F-4.9b, F-4.9c)
- Repeat blocks appear as a single consolidated row showing current rep progress; tap the row to expand and see the individual phases within the block (F-4.9d)
- Opening and closing the overview never affects the workout timer or phase countdown (F-4.9e)
- Phase list uses LazyColumn for smooth scrolling on long templates (N-7)

## [0.5.0] - 2026-06-21

### Added
- Skip phase button: manually advance to the next phase at any time during a workout, including skipping to the next repetition inside a repeat block (F-4.7)
- Exit block button: when inside a repeat block, jump directly to the phase after the entire block, skipping all remaining repetitions (F-4.7a)
- Both Skip and Exit Block controls are shown simultaneously while inside a block and are distinct, clearly labelled actions

## [0.4.1] - 2026-06-21

### Changed
- BPM number colored by the zone the current HR falls into (from all defined zones), not by a fixed compliance color
- Phase name and countdown timer colored by the target zone of the current phase
- Out-of-zone signal (double vibration + beep) fires only once when the user leaves the target zone, and only if they were inside it first; starting a phase already outside the target zone does not signal
- No live HR reading shows "--" instead of the last measured value; stale BPM is never displayed

## [0.4.0] - 2026-06-21

### Added
- Workout execution screen: start a workout from any saved template via the Play button on the template list (F-4.1)
- Live display of current BPM (large font), current phase name, and MM:SS countdown timer (F-4.2)
- Repeat-block display shows "Repetition X of Y" during block phases (F-4.2a)
- Phases auto-advance when their countdown reaches zero (F-4.3)
- Vibration (350 ms) + audible tone on every phase transition (F-4.4)
- Zone compliance indicator: BPM colored green (in zone), red (too high), or orange (too low) with a directional text badge (F-4.5)
- Pause / Resume button during active workout (F-4.6)
- Screen stays on for the entire active workout via `FLAG_KEEP_SCREEN_ON` (F-4.8)
- BLE reconnect resilience: accidental strap drop keeps workout timer running on last-known BPM; GATT reconnects automatically and resumes live readings (N-6)
- Readable at 1–2 m: BPM at 80 sp, timer at 64 sp, high-contrast compliance colors (N-4)

### Changed
- `BleViewModel` is now Activity-scoped so the BLE connection persists when navigating from the monitor screen into a workout
- `BleUiState` gains a `Reconnecting` state to distinguish accidental drops from intentional disconnects

## [0.3.1] - 2026-06-20

### Added
- Edit existing phases and blocks in-place (edit icon on each card, dialog pre-filled with current values)
- Multi-zone support per phase: select multiple HR zones (e.g. Gray + Blue for a cooldown)
- Editing existing templates: edit icon on template list opens builder with all content pre-loaded; save renames and replaces sequence atomically
- Editing blocks: change repeat count, add/remove phases within a block via the block edit dialog

### Changed
- Default phase duration changed from 0:30 to 5:00
- Template list row: rename dialog replaced by full-content edit (name editable at top of builder)
- Database migrated from version 2 to 3: `zoneId INTEGER` column replaced by `zoneIds TEXT` (comma-separated) in both `template_sequence_items` and `block_phases`; existing single-zone data preserved

## [0.3.0] - 2026-06-20

### Added
- Workout template builder with individual phases (name, mm:ss duration, HR zone) (F-3.1, F-3.2)
- Repeat block support: ordered list of ≥2 phases with a fixed repeat count set at creation (F-3.2a, F-3.2b, F-3.2c)
- Flat, one-level sequence model — repeat blocks cannot be nested (F-3.2b)
- Template list screen with rename and delete (F-3.6)
- Room schema for templates: `workout_templates`, `template_sequence_items`, `block_phases` tables with cascade-delete foreign keys
- Database migration from version 1 to 2 (existing HR zone data preserved)
- Navigation from main screen to Templates and from Templates to the builder

## [0.2.2] - 2026-06-20

### Changed
- Adjusted HR Zones to polar-modeled zones

## [0.2.0] - 2026-06-20

### Added
- HR Zone management screen with full CRUD operations (create, edit, delete zones)
- Karvonen formula calculator for automated zone seed generation
- Room database persistence layer with HrZone entity and DAO
- Zone repository pattern for data access abstraction
- ZoneViewModel for state management of zone operations and dialogs
- Zone form validation with name, BPM range (min/max), and color picker
- 10-color palette for zone customization and visual distinction
- App-level dependency injection scaffolding with PolarPhasesApp class

### Changed
- App structure refactored to support multi-screen navigation with MainActivity routes
- Updated Gradle build configuration to support Room database and data persistence

## [0.1.0] - 2026-06-20

### Added
- BLE scan and discovery of Polar H10 chest strap
- GATT connection and HR Measurement characteristic (0x2A37) parsing
- Live heart rate display with real-time BPM
- Dual tracking support (simultaneous connection to Polar Beat without interference)
- UI state machine for scan → connect → monitor flow
