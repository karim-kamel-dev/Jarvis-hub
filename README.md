# Jarvis OS Hub

**Status: experimental, incomplete.** A working prototype: the tabs open and the Termux bridge works, but it has only been run on the author's own phone and several pieces are unfinished.

Android (Kotlin + Jetpack Compose) command center with four tabs: Hub, Models & Tools, Library and Doctor. It talks to Termux through `RUN_COMMAND`, to a local `llama-server` (Qwen 1.5B) on `http://127.0.0.1:8080`, to a unified TTS layer, to the local library in `~/jarvis/library/`, and to an Arabic voice path (`.m4a` -> 16 kHz mono WAV via ffmpeg -> text).

## Build the APK with GitHub Actions

1. Push to the repository, open a pull request, or run it by hand: **Actions** tab -> **Build APK** -> **Run workflow**.
2. The workflow uses Temurin JDK 17, the Android SDK and Gradle caching. It runs `./gradlew testDebugUnitTest`, then `./gradlew assembleDebug`.
3. When it finishes, open the run and download the artifact **jarvis-os-hub-debug-apk** (it contains `app-debug.apk`) from the Artifacts section.
4. Unzip it and install `app-debug.apk` on the phone (allow installs from unknown sources for your file manager or browser).

The debug build is signed with a throwaway debug keystore that the workflow creates on the runner. Because that key is new on every run, uninstall the previous build before installing a new one if Android reports a signature conflict.

## Termux setup (once, on the phone)

1. Install Termux (and optionally Termux:API) from F-Droid.
2. In Termux, allow other apps to run commands:

   ```bash
   mkdir -p ~/.termux
   echo "allow-external-apps=true" >> ~/.termux/termux.properties
   termux-reload-settings
   ```

   If the line already exists, set it to `true` instead of adding a second one.
3. Open Jarvis OS Hub and grant the "Run commands in Termux environment" permission when Android asks (Settings -> Apps -> Jarvis OS Hub -> Permissions -> Additional permissions, if it does not ask).
4. Open the **Doctor** tab and run the checks. The app creates `~/jarvis/library`, `~/jarvis/tools`, `~/jarvis/tmp` and `~/jarvis/bridge.sh` when needed. Command output goes to `~/jarvis/tmp/last_output.log`.
5. For the voice path install the tools the Doctor tab suggests, for example: `pkg update -y && pkg install -y ffmpeg python termux-api aria2`.

## What you must provide on the device

- A `llama-server` build and the model file `~/llama.cpp/models/qwen1.5b.gguf` in Termux. The app does not ship them.
- A local Arabic speech-to-text engine for the last step of the voice path. The app converts audio and calls the engine, it does not include one.
- Microphone permission for recording.

## Notes

- `./gradlew` needs execute permission (`chmod +x gradlew`). The workflow does this for you.
- Termux and audio behavior can only be confirmed on a real phone. Passing CI means the code compiles and the unit tests pass, nothing more.

## What it cannot do

- Nothing works without Termux installed and configured, and without a local `llama-server` and
  model file you supply yourself.
- The Arabic voice path stops at the transcription step unless you install a speech-to-text engine
  on the phone.
- No cloud, no accounts, no sync. Everything runs on the device.
- No automated UI tests. Passing CI means it compiles and the unit tests pass, nothing more.
- The package name is still the placeholder `com.aistudio.jarvisoshub.qxmkvp`.

## Licence

MIT, see [LICENSE](LICENSE).
