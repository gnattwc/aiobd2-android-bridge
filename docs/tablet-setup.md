# Tablet setup

How to run Claude Code and aiobd2 on an Android tablet next to this app. Tested
on Android 16 (arm64).

## 1. Termux and Ubuntu

Install Termux from F-Droid or GitHub, not the Play Store. Then, in Termux:

```bash
pkg install proot-distro
proot-distro install ubuntu
proot-distro login ubuntu
```

`proot` gives you an ordinary Ubuntu file layout without root, so Python and
Node packages install normally. It isn't a VM and shares the tablet's network,
which is why `127.0.0.1` reaches this app.

## 2. aiobd2 and Claude Code

Inside Ubuntu, install [uv](https://docs.astral.sh/uv/) and
[Claude Code](https://code.claude.com/docs), then:

```bash
export UV_PYTHON_PREFERENCE=only-managed
git clone https://github.com/gnattwc/aiobd2.git && cd aiobd2
uv sync
claude mcp add aiobd2 \
  --env AIOBD2_PORT=socket://127.0.0.1:35000 \
  --env AIOBD2_SETTLE=1 \
  --env UV_PYTHON_PREFERENCE=only-managed \
  -- uv --directory "$PWD" run aiobd2
```

`UV_PYTHON_PREFERENCE` matters: without it, uv may pick up Termux's own Python
and some packages fail to build.

## 3. Try it without a car

1. In Ubuntu, start the ELM327 emulator that comes with aiobd2's dev
   dependencies:

   ```bash
   cd aiobd2 && uv run python -m elm -b /dev/null -n 35001 -s car
   ```

2. In the app, leave the emulator field at `127.0.0.1:35001` and tap
   **Connect**. Android requires the **Nearby devices** permission for this
   too, although it doesn't use Bluetooth.
3. In a second Termux session, log in to Ubuntu, run `claude` in the `aiobd2`
   folder and ask for the battery voltage.

## 4. In the car

Pair the adapter in Android Settings, then tap it in the app instead of using
the emulator field. Everything else is the same.

If the adapter stops answering after the engine is started, tap Disconnect, then
tap the adapter again. If that doesn't help, unpair it and pair it again.

## Troubleshooting

- **Termux or Claude Code gets killed in the background.** Android 12 and later
  limit background processes. Over ADB:

  ```bash
  adb shell settings put global settings_enable_monitor_phantom_procs false
  ```

- **`rpds-py` fails to build.** Set `UV_PYTHON_PREFERENCE=only-managed`, delete
  `.venv` and run `uv sync` again.
- **aiobd2 gets "connection refused".** The bridge isn't connected. Check the
  status in the app.
