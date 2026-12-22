# NetPause

NetPause is a native Android app that pauses internet access for one device or the whole network. I built it to turn a trip through my Huawei router’s admin panel into a single tap on my home screen. The router restores access on schedule, even if I close the app.

[![NetPause widget with controls to pause all devices for 15 minutes or until resumed](docs/media/netpause-widget.jpg)](docs/media/netpause-widget.mp4?raw=1)

[**Watch the 20-second widget demo**](docs/media/netpause-widget.mp4?raw=1) · MP4, 8.3 MB · Simulated countdown

## Inside the app

<p align="center">
  <img src="docs/media/network.png" width="32%" alt="Connected devices with the current phone marked You">
  <img src="docs/media/pause-duration.png" width="32%" alt="Pause duration sheet with 20 minutes selected for this phone">
  <img src="docs/media/active-pause-ar.png" width="32%" alt="Arabic right-to-left screen showing 10 minutes remaining for all devices and a Resume button">
</p>

*Android 16 emulator with sample devices. The app and widget follow the phone’s language or your choice of English or Arabic.*

- **Pick a device.** NetPause marks your phone in the device list. Give other devices familiar names without changing them on the router.
- **Choose a break.** Pause one device or everyone for 10 minutes, 20 minutes, a custom duration or until you resume.
- **Use the widget.** Start an all-device pause, follow the countdown or resume early. The widget also picks up a single-device pause started in the app.
- **Switch phones.** Refresh on another authorized phone to see and resume the same pause. NetPause supports one active pause per router.

## Why the timer survives a force-stop

The router lets you schedule when devices are *allowed* online. If I pause a tablet for 15 minutes at 18:00, NetPause creates a [parental-control schedule](app/src/main/java/com/example/netpause/PauseSchedule.kt) that allows access again at 18:15. The phone displays the countdown, but the router enforces the deadline.

In a [test on a Galaxy A16](docs/router-feasibility.md#app-acceptance-on-the-connected-phone-26-october-2026), I force-stopped NetPause during a timed pause. At the deadline, internet traffic over Wi-Fi resumed while the rule was still on the router.

### Handling router errors and stale taps

- **The router saved a rule but returned HTTP `403`.** Retrying could create a duplicate. [RouterPauses](app/src/main/java/com/example/netpause/RouterPauses.kt) reads the configuration back to verify what changed and checks for conflicts with existing parental controls.
- **A delayed Resume tap could end someone else’s pause.** The Jetpack Compose app and RemoteViews widget share a [Kotlin controller](app/src/main/java/com/example/netpause/NetworkController.kt). A WorkManager job [checks the request](app/src/main/java/com/example/netpause/WidgetAction.kt) against fresh router state and rejects it if the pause changed or the request is over a minute old.

## Using NetPause

Tested on a **Huawei HG8245X6** running **TURKCELL2 firmware V5R022C10S520**. NetPause uses this firmware’s local web interface. Other routers and firmware versions are unverified.

> [!WARNING]
> Pausing your own phone can leave it [unable to reach the router](docs/router-feasibility.md#same-phone-resume-lockout-9-november-2026). Start with a short timed pause on another device. Before pausing your phone or everyone indefinitely, make sure you have another way to reach the router.

1. Connect to the router’s Wi-Fi and allow local network access if prompted.
2. Enter the router’s private IPv4 address (default `192.168.1.1`) and admin login. Enable **Save login on this phone** if you want to use the widget, then tap **Connect router**.
3. Add NetPause from the home-screen widget picker. Change the 15-minute default in **Settings → Widget**.

Saved credentials are encrypted with an Android Keystore key and excluded from backups. The router uses unencrypted HTTP, so use NetPause only on a trusted local network.

### Limits

- Timed pauses round up to the next minute and must end before 23:59 on the router’s current date.
- The firmware requires one minute of allowed access per week, even for an indefinite pause.
- Tests confirmed IPv4 blocking. IPv6 blocking remains unverified.
- Other phones see changes on refresh. Android can delay widget updates at expiry. [Shared control](docs/project-context.md#shared-control-across-installations) was tested with a phone and an emulator.

## Build and run

Open the project in Android Studio or use PowerShell with JDK 17 and the Android SDK. Install `platforms;android-37.2`, `build-tools;37.0.0` and `platform-tools`. The app runs on Android 7.0 (API 24) and later.

```powershell
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Connect an unlocked phone with USB debugging enabled and authorize the computer. With ADB and the Android CLI on your path, run the device tests and launch the debug build.

```powershell
adb devices
.\gradlew.bat :app:connectedDebugAndroidTest
android run --apks=app/build/outputs/apk/debug/app-debug.apk
```

The standard test suite does not pause devices. Gradle leaves the app installed to preserve local settings. Reports are under `app/build/reports/`.

<details>
<summary>Windows troubleshooting and Arabic layout checks</summary>

If multiple devices are connected, set `ANDROID_SERIAL` for Gradle and ADB and use `--device` for the Android CLI.

If Gradle or the Android CLI reports `Unable to establish loopback connection`, set a temporary directory for the PowerShell session and retry.

```powershell
$androidTemp = "$env:USERPROFILE\.android\tmp"
New-Item -ItemType Directory -Path $androidTemp -Force | Out-Null
$env:JAVA_TOOL_OPTIONS = "-Djdk.net.unixdomain.tmpdir=$androidTemp -Djava.io.tmpdir=$androidTemp"
```

To check Arabic on Android 13 or later, select **Phone language** in NetPause, set the app locale and inspect the right-to-left layout. Run the last command afterward to clear the override.

```powershell
adb shell cmd locale set-app-locales com.example.netpause --locales ar
android run --apks=app/build/outputs/apk/debug/app-debug.apk
adb shell cmd locale set-app-locales com.example.netpause
```

</details>

[Router protocol research](docs/router-feasibility.md) · [Sanitized test evidence](docs/router-test-evidence.json) · [Project decisions](docs/project-context.md)
