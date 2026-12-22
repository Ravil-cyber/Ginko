# HyperOS test build

This branch preserves the upstream resizable 2×2 provider and adds two fixed entries in the Android system widget picker: Ginko 4×2 and Ginko 4×4. The entries use shared template storage, configuration, scheduling and rendering. All provider IDs are included in placement tracking. The editor labels the fixed providers using their declared dimensions. The renderer prefers plausible sizes from Android, falls back to the legacy dimensions, and estimates the requested fixed size only when both are missing or implausibly small. The estimate is not guaranteed to match a launcher that reports incorrect geometry.

## Build on Windows

From the branch checkout in Android Studio, use JDK 21 and install Android SDK platform 37.2 and the matching build tools. Run in the repository root:

    gradlew.bat spotlessCheck lintDebug testDebugUnitTest assembleDebug

The debug APK is in `app/build/outputs/apk/debug/`. Its application ID is `io.github.hazymorning.ginko.hyperos.debug` and the default label is Ginko HyperOS, so it can be installed alongside official Ginko. Keep the original application and its templates; this test app has separate data. Export/import your templates when needed. The official update/signature checks have not been weakened; the fork should be updated by rebuilding this branch, not by installing the upstream APK over it.

## Xiaomi 17T manual acceptance

1. Install the debug build alongside the existing app (do not uninstall the latter). In the system Android widget picker, find the three entries: base Ginko 2×2, Ginko 4×2, Ginko 4×4.
2. Place all three using the picker, not the in-app pin shortcut (which remains the upstream 2×2). Select a template in each. Verify Weather renders the hourly graph on 4×2 and the taller forecast on 4×4; the 2×2 should keep the compact layout. Verify a custom transparent clock does not have flattened numerals.
3. Reopen the editor for each widget: declared fixed size must be retained, and a save must update the correct widget. For the flexible 2×2, resize on the home screen and check that it is redrawn using the new size if the launcher supplies it.
4. Test local time, battery, optional weather and calendar permissions, and all tap areas. Reboot and check the three widgets update again. Delete only the test widget and check the remaining ones continue updating.
5. If a fixed widget still stretches, use a temporary HTML template with a 40×40 CSS-pixel square and `widget.width`/ `widget.height` text; save screenshots of the editor and installed widget. Do not consider the HyperOS defect resolved until the physical-device check passes.

No GitHub Actions run is required. Build/test results must refer to this exact branch revision.
