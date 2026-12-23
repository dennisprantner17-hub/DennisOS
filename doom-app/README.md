# DOOM Tolino — independently installable application
DOOM engine: DoomGeneric (https://github.com/ozkl/doomgeneric), upstream commit
e257a09527062bfb986b6e5e0780839b6cbd5b71. Engine and Android frontend
are under GPL-2.0-or-later (see LICENSE and original copyright notices).
The separate APK is included as an unlinked aggregate in DennisOS and has its
own app ID, process, storage and Android installer. DennisOS only launches it.

Game data: id Software DOOM Shareware v1.9, original unmodified archive
https://ftp.gwdg.de/pub/misc/ftp.idsoftware.com/idstuff/doom/doom19s.zip
SHA-256 cacf0142b31ca1af00796b4a0339e07992ac5f21bc3f81e7532fe1b5e1b486e6.
The original shareware terms and copyright apply, not GPL. The DOS archive is
extracted locally without executing the installer; the WAD is not modified.
The commercial game data is not included.

Build with Android SDK API 19 and NDK 25.2.9519653. On macOS:
    export ANDROID_HOME=/path/to/sdk
    bash native/build.sh
    bash gradlew -Pandroid.aapt2FromMavenOverride="$ANDROID_HOME/build-tools/35.0.0/aapt2" assembleDebug
The corresponding source includes the Android backend and frontend and the
upstream engine. The bundled apk was built using this source and the existing
DennisOS signing configuration. This game does not request network access.
Version 1.0 uses a grayscale framebuffer, 4/8/12 FPS screen update, touch
controls and local original shareware saves. Audio disabled.

Version 1.2: selectable DU and experimental A2 per-view NTX waveform requests (fallback: grayscale). Vendor View method and waveform identifiers are documented in the KOReader Android launcher NTX/Tolino controller (https://github.com/koreader/android-luajit-launcher/blob/master/app/src/main/java/org/koreader/launcher/device/epd/freescale/NTXEPDController.kt). Eight-way touch pad, optional strafe, swipe/tap aim, large fire/use controls, 70%/50% game-speed option. Hardware refresh performance is device-dependent.

Version 1.3: inherits the brightness parameter from the DennisOS launch intent, keeping the same 1.2 native game library and controls.
