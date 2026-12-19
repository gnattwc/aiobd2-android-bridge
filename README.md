# aiobd2-android-bridge

A small Android app that lets [aiobd2](https://github.com/gnattwc/aiobd2), an
MCP server for car diagnostics, reach a Bluetooth OBD-II adapter from Termux on
the same tablet or phone.

Termux can't open Bluetooth Classic connections; only a native Android app can.
So this app holds the Bluetooth link and relays the bytes to a TCP port on the
device:

```text
Claude Code + aiobd2 (Termux) ── 127.0.0.1:35000 ── this app ── Bluetooth SPP ── adapter ── car
```

It only moves bytes and knows nothing about OBD. With it, the whole setup runs
on one Android tablet in the car.

> **Testing status:** an earlier version was used with a vLinker MS adapter, a
> Lenovo tablet on Android 16 and a 2009 Mazda 3. This version changed the
> Bluetooth code and has so far been tested only with an emulator on that
> tablet, not with a real adapter.

## Use it

1. Pair the adapter in Android Settings → Bluetooth.
2. Open the app and allow **Nearby devices** and **Notifications**.
3. Tap the adapter in the list. The status should show the link as UP and
   `tcp: 127.0.0.1:35000`.
4. Point aiobd2 at `socket://127.0.0.1:35000`.

[docs/tablet-setup.md](docs/tablet-setup.md) covers the Termux side, and how to
try everything without a car.

If the link drops, the app closes the port and says so; tap the adapter again
to reconnect.

## Security

The port listens on `127.0.0.1` only, so nothing on your network can reach it.
But **any app on the same device can connect to it** while the bridge is on, and
could send commands to the car, including clearing trouble codes. There is no
password. Use a device you trust, and tap Disconnect when you're done.

## Build

Needs Android 12 or later on the device, and JDK 17 plus the Android SDK
(platform 36) on the computer. There is no prebuilt APK.

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/Android/Sdk
./gradlew test assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## How it works

| Part | Job |
|---|---|
| `BridgeService` | Foreground service that owns the link and the port, so Android doesn't kill it mid-drive |
| `DeviceLink` | Interface for the car side: `BtSppLink` (Bluetooth) or `TcpDebugLink` (an emulator) |
| `TcpServer` | Accepts one client at a time and drops stale adapter bytes before each one |
| `Pump` | Copies bytes both ways until one side goes away |
| `MainActivity` | Device list, emulator field and live status |

The Bluetooth link stays open while clients come and go, because reopening it is
the unreliable part. `Pump` and `TcpServer` see only streams, so they are tested
on a plain JVM with no device or car.

It deliberately doesn't reconnect by itself, serve several clients, or use the
internet. The `INTERNET` permission is there because Android requires it for any
socket, including a local one.

## Safety

Use it at your own risk, and don't operate it while driving.

## License

[MIT](LICENSE)
