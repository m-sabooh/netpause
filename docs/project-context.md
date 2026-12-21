# NetPause project context

Last updated: 2026-12-21. The requirements below are the baseline for future sessions.

## Purpose and current state

NetPause controls internet access for devices on the same network. The baseline agent guide lists device discovery, individual or all-device pause, and timed restoration as its main use cases.

The native Kotlin/Compose app implements the selected Stillwater/Pulse UI with Lively motion. On 2026-10-25 the owner authorized application/router logic and live testing only on the USB-connected phone, explicitly excluding all-device testing. The UI now uses real device discovery, a background controller, Wi-Fi-bound HTTP, encrypted remembered credentials, and durable local settings/names. Timed pause, replacement, resume, and shared state recovery have an initial implementation using app-owned router records and readback. Corrected user-entered credentials succeeded on the USB-connected phone. Authenticated discovery, own-phone identification, encrypted credential round-trip, timed phone-only pause, and recovery of the active countdown after app restart passed. Wi-Fi-bound IPv4 ping and HTTP were blocked while local router HTTP remained available. On 2026-10-26 automatic restoration passed with the app force-stopped and the binding still installed: interface-bound ping and Android Wi-Fi Network-bound HTTP both returned after the router deadline. A separate early manual-resume test passed and cleanup left zero bindings and the existing template. An earlier run lost Wi-Fi association and was inconclusive; that behavior did not recur in the successful run. Source-address-only HTTP probes can fall back to cellular and are not valid Wi-Fi acceptance evidence.

Implementation limits: timed deadlines round upward to the next minute and must end before 23:59 on the current router date; unsupported boundaries fail before mutation. This is a temporary implementation guard, not a new product duration requirement. Indefinite pauses are enabled using a date-unbounded template and a one-minute weekly allowed slot (`00:00`–`00:01` on the previous router weekday); on 2026-10-27 both timed and indefinite pauses were verified for specific devices and all devices (multi-week uninterrupted indefinite pauses still have that one-minute weekly slot). The home-screen widget is implemented with the reference’s 15-minute configurable default; see its implementation notes below. Multiple-phone concurrency, IPv6, and router restart/date boundaries remain acceptance gaps. The owner’s phone-only test authorization applies to this session, not future sessions.

The app compiles with SDK 37.2, targets API 37, and supports API 24+. `NetworkController` survives activity recreation; router reads provide shared pause state. `AppStorage` protects remembered credentials with an Android Keystore AES-GCM key in no-backup storage. The HTTP client refuses redirects and restricts configured hosts to private IPv4 literals. See `../README.md` for setup and commands.

Arabic UI verification on 2026-10-27 used an English-language Android 16 emulator with Arabic selected inside the app. Menus and bottom sheets require explicitly provided localized Compose resources because their window hosts replace the localized context. Native permission dialogs also use the selected app language. The screen walkthrough covers settings, connection and validation, device details, renaming, pause modes, active pauses, target selection, replacement, and stale/error/loading states. Pause states use synthetic test data; this establishes UI behavior only and adds no router acceptance evidence.

## Design direction confirmed on 2026-10-23

- **Selected design and motion reference:** `../design-explorations/codex/11-stillwater-pulse-motion.html` with **Lively** animations. The owner confirmed this choice on 2026-10-23. Use it as the reference for native Android implementation, while respecting system reduced-motion preferences.
- Use Stillwater's structure, layout, typography, and components with Pulse's color palette: plum text, magenta accents, and pale pink surfaces.
- Omit the bottom navigation bar. Open Settings from the top-bar button and return using the top back arrow; duplicating Settings in a bottom bar is unnecessary.
- Keep screen copy focused on the current state, available actions, and consequences the controls do not already explain.
- Show 16 sp device names in rows at least 72 dp tall on the network screen. Show IP addresses in Device details.
- Use a 214 dp idle network card at default text size to give the router image room above the 52 dp Pause all devices button. Other primary actions have a 56 dp minimum height.
- The 10- and 20-minute pause presets share the available row width equally, and setup and pause instructions use 14 sp text.
- The approved three-screen refresh keeps the current forest-green palette. Device Details and Pause Duration use draggable bottom sheets with a centered handle. Device Details promotes the name, labels the IP, and leads with Choose duration. Pause Duration offers 10 and 20 minutes, Custom duration, and Until I resume in one group. Custom reveals the minutes field with a spring expansion and collapses quickly when another option is selected.
- Rename Device uses the same centered drag handle. Its Back arrow returns to Device Details for the same device and discards any unsaved edit.
- Active Pause gives the paused state and its target separate lines, omits the decorative pause icon, and anchors Resume internet below the scrollable status. The countdown and scheduled resume time remain visible for timed pauses.
- The related full-screen and widget specimens are in `../design-explorations/codex/11-stillwater-pulse.html`. The in-app flows and motion are implemented natively; the launcher widget now follows these specimens using RemoteViews.
- **Widget default implementation:** The 2026-10-27 widget implementation follows the current agent guide, existing saved setting, and explicitly supplied HTML reference at 15 minutes. The earlier interview below specified 30 minutes. Keeping 15 avoids silently changing existing settings; this is an implementation choice, not a separately reconfirmed interview decision.

## Settings layout

Settings groups three rows under Router Configuration, Language, and Widget. The router row opens connection setup, where users choose whether to save the login. Android requests local network access when an action needs it. Language and the widget's default pause duration open bottom sheets with a Close button.

## Network loading and refresh

The network screen uses pull-to-refresh, with a matching accessibility action on the app title. The pull indicator retracts on release and the floating status pill shows refresh progress. With system animations enabled, the pill rises and fades in, then slides down and fades out. Existing devices stay visible during refresh. The first load from a remembered router login uses skeleton placeholders that pulse when system animations are enabled. Connection errors and stale state stay visible inline.

On 2026-12-08 the owner specified that the phone row shows its device name with a **YOU** tag (**أنت** in Arabic), and that Resume is the only action on the active-pause screen. A saved custom name takes precedence over the discovered device name.

## Product decisions confirmed on 2026-10-20

- **Audience and purpose:** A personal side project for the owner and a family member. Replace the old, complex router admin panel with a modern, easy-to-use mobile app for managing connected devices.
- **Quality and scope:** This is not intended as a production-grade or broadly supported product. Keep implementation proportional to household use while retaining correct behavior, error handling, and safe restoration of access.
- **Platform:** Native Kotlin Android app.
- **Router:** Huawei HG8245X6. Support for other router models is outside the current scope. The tested firmware is listed below; compatibility with other firmware is not established.
- **Connectivity:** Local network control only. Remote access is outside scope.
- **Languages:** English and Arabic, including Arabic RTL support.
- **App name:** Keep the brand name `NetPause` in English in every language, including Arabic (confirmed 2026-10-27).
- **Setup defaults:** Start the router address at `192.168.1.1` and allow editing. Follow the phone's language by default, with an English/Arabic override in app settings.
- **Credentials:** Users enter their router credentials because defaults differ. Remember credentials securely so users do not have to enter them whenever the app opens and widget actions can authenticate without a login form. Follow the feasibility report's Keystore-backed storage guidance; do not hardcode shared defaults.
- **Multiple phones.** The owner and family member may control the same router from separate phones. Shared pause status and control on router refresh are sufficient for version one. Immediate cross-phone updates are deferred. Shared refresh and control passed on a phone and an emulator. Testing with two physical phones remains open.
- **Excluded feature:** Board/display-brightness control was copied into the baseline guide by mistake and has been removed. This project has no board/display requirement.

## Core behavior confirmed on 2026-10-20

- **Pause targets:** A specific device or all devices. Users must be able to identify and pause their own phone.
- **One active pause:** For version one, there is one active NetPause pause at a time, targeting either one device or all devices. Independent simultaneous device pauses and overlapping global/individual pauses are outside first-version scope.
- **Replacing a pause:** Resume the current pause before selecting a new target. If a pause appears while the duration sheet is already open for a different target, confirm replacement. Replacement must retain the one-active-pause rule and retire the old timer. Report the new pause as active after router readback confirms it.
- **Pause modes:** Pause indefinitely until manually resumed, or pause for a duration chosen by the user.
- **Duration entry:** Use minutes. The owner's expected use is 10 or 20 minutes; hours-based input is unnecessary. This does not change the previously specified 30-minute widget default or impose an unstated maximum duration.
- **Early resume:** A user may restore access before the countdown ends. This cancels that pause's timer; the user does not have to wait for expiry.
- **Device names:** Users can set custom names. Store these on the local Android device; do not change names on the router. Names are not required to sync across phones.
- **Widget default:** The widget's timed action uses 30 minutes initially. Users can change that default in app settings. The in-app duration choice is not limited to this default.

### Home-screen widget states

The owner specified these states and actions:

| State | Display and available actions |
|---|---|
| No active pause | Two actions: pause all devices indefinitely, or pause all devices using the configured default duration. |
| All devices paused indefinitely | Offer manual resume. |
| All devices paused with a timer | Display the running countdown and offer manual resume, cancelling the timer. |
| A selected device paused indefinitely | Offer manual resume for that device. |
| A selected device paused with a timer | Display the running countdown and offer manual resume for that device, cancelling its timer. |

The same widget follows the single current pause. Its idle buttons pause everyone; pausing a TV in the app changes the widget to the TV's countdown/resume state; resuming returns it to the idle buttons. The owner confirmed this behavior. Separate widget target configurations have not been requested.

Custom names and own-phone identification are confirmed device-list features. Offline history, favorites/groups, and recurring schedules have not been requested as first-version requirements.

## Launcher widget implementation, 2026-10-27

`NetPauseWidget` supplies one resizable home-screen widget whose copies follow the single active pause. Idle actions pause all devices indefinitely or for the saved duration. Active states show the current target, manual resume, and a launcher-hosted countdown for timed pauses. It follows app language, Arabic RTL, and local device names. Remembered Keystore-protected credentials are required; setup and permission problems open the app.

The minimum is 140 × 140 dp with a requested default of 2 × 2 launcher cells. The connected phone previously reported about 156 × 188 dp for 2 × 2. Actual sizes depend on the launcher.

On 2026-12-20 the owner requested larger actions and countdowns with less text. The former fixed 48 dp buttons and 12 sp labels left large gaps when resized and wrapped on narrow widgets. The owner found the first revision too large and asked for the app icon at every size. The icon sits beside the title on compact widgets and above it on taller widgets and longer status messages. The buttons grow with the widget and use 14 to 19 sp labels. Idle shows the scope once, followed by **Until I resume** and the configured duration. These actions stack except on wide, short widgets (at least 300 dp wide and under 250 dp tall). A timed pause centers the target and countdown above Resume. The last check stays in the header accessibility description and appears visually from 250 dp tall when available. Shorter widgets reserve room for the controls and taller Arabic text. Android 12+ selects among responsive RemoteViews. Older launchers use their size options. The countdown uses a bounded height so it stays proportional on large widgets, with platform text auto-sizing from API 26 and a fixed text size on API 24 and 25.

On 2026-12-21, after a multi-angle widget audit, the owner chose the **Signal Flip** redesign with `#073A34` (`Deep`) as the surface for both Idle and Active states. Idle uses `#073A34` with a subtle `#1B4738` border, a top status pill (`Online` / `متصل`), a compact top-bar refresh action, a primary `#D9F58C` (`Lime`) timed-pause button (`15 min` / `١٥ دقيقة` with timer icon), and a secondary `#124D43` (`#3B7D70` border) indefinite-pause button (`Until I resume` / `حتى أستأنف` with pause icon). Active pauses keep `#073A34` with a `1.5 dp` `#D9F58C` active perimeter ring, a `Paused` / `متوقف` pill, target icon and name, bold tabular `Lime` countdown, `Resumes at HH:MM` (`يُستأنف عند`) or `Until you resume` subtitle, and a `#D9F58C` `Resume` button with play icon. Checking/updating and first-time setup use the darker `#14201C` surface with an indeterminate `ProgressBar` and distinct `Updating…` copy during pause mutations; error/offline states shift to `#2A1716` with a `1.5 dp` `#C94D40` border, alert/Wi-Fi-off iconography, specific short titles (`Ends past 23:59`, `Status changed`, etc.), and error details on tall widgets.

Layout and localization fixes in this revision: `minWidth`/`minHeight`/`minResizeWidth` lowered to `110 dp`, `minResizeHeight` lowered to `64 dp` (unlocking `3×1`/`4×1` strips and landscape heights), and `maxResizeWidth`/`maxResizeHeight` capped at `420 × 360 dp`; buttons are capped at `48–52 dp` (no weight-based slab bloat) and stay side-by-side on all `>= 240 dp` wide widgets; Android 12+ concentric system widget radii (`@android:dimen/system_app_widget_background_radius` and `system_app_widget_inner_radius`) are used on API 31+; API 24–30 sizing reads orientation-aware width/height bounds; `includeFontPadding="false"` was removed from non-chronometer text to prevent Arabic diacritic clipping; Arabic widget durations format Eastern Arabic numerals consistently and wrap device names and times with `BidiFormatter`; widget font scale is capped safely (`1.0×–1.22×`) with `dp`-bounded `Chronometer` auto-sizing; and TalkBack reads the live `Chronometer` directly without container description overrides.

The 2026-12-21 Android 16 phone verification (`SM-A165F`, synthetic data only, no router mutations) passed `:app:testDebugUnitTest`, `:app:lintDebug` (zero errors, zero new warnings), and all synthetic `WidgetTest` assertions across 27 launcher sizes (`3×1`/`4×1` strips through `4×4` and `414×494 dp`), 10 states, English and Arabic RTL, and `1.0×` through `2.0×` system font scales, with rendered PNGs visually inspected. Live physical-launcher resizing and router acceptance remain separate.

`NetPauseApplication` owns one process-wide controller, with a mutex serializing app and widget operations. WorkManager handles widget actions, one 30-minute periodic refresh while widgets are installed, and an expiry readback. Widget update broadcasts reuse the periodic job. On the Android 16 emulator, finishing a one-shot read changed the WorkManager reschedule receiver. Android responded with another widget update, which queued another read. Each mutation checks the displayed pause identity, target, deadline, router address, and request age against fresh router state. Idle actions cannot replace an existing pause. Interrupted worker attempts refresh instead of replaying a write. Pending, error, unknown, and expired displays never present pause success before readback. A last-checked timestamp makes refresh-based shared control explicit.

Background expiry refresh is best effort under Android power management; the router schedule remains responsible for restoration. Widget-specific physical-launcher, process-death, offline/network-switching, and two-phone acceptance have not been established by this implementation. Ordinary tests use synthetic state and do not authorize live household pause operations.

Emulator verification on Android 16 passed the debug build, 14 JVM tests, and all 10 instrumentation tests. Lint reported zero errors and the three existing dependency-update warnings. English and Arabic widget renders were visually inspected; idle controls stay within both 250dp and 360dp widths. A real `AppWidgetHost` received setup state through the provider and WorkManager. An emulator-local HTTP fixture exercised timed and indefinite all-device pauses, selected-device resume, stale-action rejection, preservation of an unrelated template, and recovery of remembered credentials when display preferences lag an interrupted save. This establishes application behavior against a fixture, not new household-router acceptance.

## Shared control across installations

The router stores the pause binding and, for a timed pause, its schedule. This makes shared control feasible without transferring a phone-side countdown: another authorized phone on the local network can read router configuration and request removal of the app-owned pause. Automatic restoration must continue to use the router's schedule.

Read current status from the router on refresh, so Phone B can discover and resume Phone A's pause and Phone A sees that change on its next refresh. The owner confirmed that this is sufficient for version one. Immediate updates on other phones can be implemented later; they are not part of the initial implementation.

A second installation must recover the shared binding's target, pause mode, and deadline from router state so it can resume without the first phone's local data. Verify router state before and after changes and preserve unrelated parental-control rules.

On 2026-11-09, a live test with OdysseyA16 and an Android 16 emulator used OdysseyA16 as the sole pause target. The phone started an indefinite pause. The emulator discovered its target and mode on refresh and resumed it, and the phone showed idle on refresh. The emulator then started a two-minute pause. Both installations showed the same deadline, the emulator returned to idle at expiry, and the phone regained Wi-Fi internet. During the timed pause the phone temporarily lost its Wi-Fi IPv4 connection, interrupting the phone process-restart check. In a separate two-minute pause started on the phone, a fresh emulator process recovered the target and deadline from the router and resumed early. Wi-Fi-bound IPv4 probes verified the interruption and restoration. Final router readback matched the baseline of zero bindings and one existing template.

Later on 2026-11-09, the owner reported that Wi-Fi Settings could not reconnect during a pause and they had to resume from another device. An authorized phone-only timed test reproduced the lockout. Android lost IPv6 gateway reachability, then lost its Wi-Fi IPv4 address and timed out provisioning it. The phone recovered after the deadline when Wi-Fi was toggled, before the rule was removed. Same-phone resume remains unreliable when this happens. See the [lockout reproduction](router-feasibility.md#same-phone-resume-lockout-9-november-2026).

The owner also tested the separate internet MAC filter and reported that it disconnected the phone from Wi-Fi. Both tested Huawei controls fail the local-connectivity requirement on this setup. A replacement pause mechanism remains unverified.

The feasibility test observed that another admin login invalidates an existing session. Handle expired sessions with bounded reauthentication and errors rather than repeated competing logins. Serialization within one app does not coordinate separate phones; conflicting or stale actions require explicit handling and two-phone testing. A single-active-pause product rule does not prove concurrent requests are safe.

Local custom names are not router data. Sharing pause control does not automatically share names or app preferences between installations.

## First-version acceptance checklist

These checks describe required outcomes, not completed tests:

- Enter and securely remember router credentials; reopen the app and use widget actions without re-entering them. Verify the editable router address, system-language default and English/Arabic override, Arabic RTL, locally saved device names, own-phone identification, and the configurable widget duration default.
- Pause either one device, including this phone, or all devices. Support indefinite and timed pauses entered in minutes, with only one active NetPause pause at a time. Verify that the active-pause screen offers Resume and that any confirmed replacement retires the old pause and timer. Verify that local router control remains reachable while internet access is paused.
- Restore access automatically at the router deadline even if the initiating app is closed or its phone leaves the network. Manually resume early and confirm that the cancelled timer cannot affect a subsequent pause.
- Verify ordinary 10- and 20-minute use and a short pause spanning midnight. Not needing hours-based input does not eliminate date-boundary correctness.
- Verify every widget state in the table against confirmed router state, including a selected-device pause started inside the app. Distinguish pending, failed, and stale/unknown state rather than reporting success before readback.
- On two phones, refresh to discover the same active pause, resume from the other phone, then refresh the initiating phone to see the change. Exercise login invalidation and conflicting/stale requests without modifying unrelated parental controls.

## Established technical evidence

The [router feasibility report](router-feasibility.md) records a live test on 2026-10-19 against a Huawei HG8245X6 (user-supplied model HG8245X6-10), firmware V5R022C10S520, ISP customization TURKCELL2. The [sanitized test evidence](router-test-evidence.json) supports that report.

- Listing devices and pausing one Android phone's IPv4 internet access worked while Wi-Fi and local router access remained available.
- Router-side allowed-time schedules restored access automatically. Removing the test binding restored access manually. Cleanup matched the original router configuration.
- All-device control was inspected but was not activated. IPv6 blocking was not verified because the test network had no working IPv6 baseline.
- The tested router uses private web-management endpoints. Requests can return HTTP errors even after changing configuration, so readback is necessary before retrying or reporting success.
- Router schedules are the demonstrated restoration mechanism. A phone countdown alone cannot guarantee restoration after the phone disconnects or shuts down. Minute precision and date boundaries still need validation.
- Indefinite pause was verified on the connected phone on 2026-10-27: empty-period templates do not block traffic and the firmware requires at least one valid allowed slot (`StartTime < EndTime`, weekday `1..7`), so indefinite pause uses `00:00`–`00:01` on the previous router weekday with empty start/end dates.

Consult the report for endpoint formats, authentication, schedule semantics, preservation of existing parental controls, and the complete remaining acceptance checks. Do not generalize these findings to other firmware or routers without testing.

## Existing repository rules

- Preserve unrelated working-tree changes.
- Test Arabic RTL for UI or translation changes.
- This is a public repository. Do not publish actual device MAC addresses or household public IP addresses.
- Keep actual router credentials and session tokens out of this public repository. The guide's earlier permission to expose credentials has been replaced with user-entered credentials and the report's existing handling guidance.

## Deferred scope and remaining implementation decisions

- Immediate cross-phone updates are explicitly deferred. Version one uses refresh.
- Simultaneous independent device pauses are outside version one. Remote access and support for other router models are outside the current scope. No board/display feature belongs here.
- The owner specified minutes-based input, not a maximum duration or a deadline-rounding policy. Set validation from verified router capabilities; do not assume arbitrarily long timers are supported. Minute-resolution scheduling and midnight/date expiration remain technical validation gaps.
- Repeated pause taps and editing an active timer have not been specified; do not add extension/restart behavior by assumption.

Keep implementation choices proportional to this household tool and preserve existing router policy. Consult the feasibility report for the broader hardware validation gaps. Requirements describe the desired app, not proof that its router operations already work.

## How to maintain this file

Record user-confirmed decisions with their reasons and distinguish them from observed technical behavior. Resolve or replace the open questions as the interview progresses. Keep transient task progress and session transcripts out of this document. Update `../AGENTS.md` when the repository architecture, commands, or standing change rules change.
