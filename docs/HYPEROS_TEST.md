# HyperOS test build

This branch preserves the upstream resizable 2×2 provider and adds fixed picker entries for 1×1, 2×1, 3×2, 4×1, 4×2, 4×4, 5×1, 5×2 and 5×4. The same catalog powers the size selector in the template list and HTML editor. Fixed sizes are persisted by Android via stable provider identities; actual geometry is resolved separately from the host's reported dimensions and, where necessary, the estimated grid. A 5×2 span can only occupy five columns if the launcher supports them.

## Build on Windows

From the branch checkout in Android Studio, use JDK 21 and install Android SDK platform 37.2 and the matching build tools. Run in the repository root:

    gradlew.bat spotlessCheck lintDebug testDebugUnitTest assembleDebug

For a single Windows checkpoint, run `scripts\G01_BUILD_CHECK.bat` from a clean checkout of the working branch. It records the exact revision, Gradle output, build status and APK SHA-256 in the ignored local `build/g01-check/<commit>/` directory. It never changes branches, installs the APK, publishes artifacts or dispatches CI. A failure leaves a log rather than reporting a successful build.

The debug APK is in `app/build/outputs/apk/debug/`. Its application ID is `io.github.hazymorning.ginko.hyperos.debug` and the default label is Ginko HyperOS, so it can be installed alongside official Ginko. Keep the original application and its templates; this test app has separate data. Export/import your templates when needed. The official update/signature checks have not been weakened; the fork should be updated by rebuilding this branch, not by installing the upstream APK over it.

## Xiaomi 17T manual acceptance (G01)

Record the branch commit, APK build/signature identity, HyperOS version, Android version, launcher version, desktop grid and display scaling. Use the five-column desktop grid for 5×2 acceptance. Do not uninstall the existing app, reset its data, or change its permissions just to complete a test.

| Check | Expected result | Result |
| --- | --- | --- |
| System picker, all 10 spans | Each entry requests its declared span; 2×2 remains resizable | Not run |
| 5×1, 5×2, 5×4 | Five columns on five-column grid; 5×2 fills width without overflow | Not run |
| App add, all 10 spans | Selected provider and template; launcher confirmation required | Not run |
| Cancel and unsupported pin | No phantom installed binding; manual picker remains available | Not run |
| Editor and home screen | Same content geometry; square stays square; tap targets remain aligned | Not run |
| Legacy 2×2, 4×2, 4×4 templates | Existing bindings keep provider and template | Not run |
| Resize flexible 2×2 | Fresh frame fits updated reported size | Not run |
| Process restart | Remove Ginko from recents, reopen editor; bindings and sizes remain | Not run |
| Reboot | Unlock, wait for work scheduling; all installed variants update without reconfiguration | Not run |
| Upgrade in place | Build with same app ID and signing key; templates and bindings remain | Not run |
| Backup restore (separate test device/profile) | Changed system IDs retain the right templates and provider spans; render cache regenerates | Not run |
| Delete one test instance | Other widgets, even on same template, continue updating | Not run |

For manual picker and pin tests record the requested span, observed launcher span, template name and screenshot. Test the clock and weather templates plus at least one transparent custom HTML template. For tap mapping use separate action areas and verify each one individually. If geometry is incorrect, use a temporary HTML template with a 40×40 CSS-pixel square and `widget.width` / `widget.height` text; capture matching editor and real-widget screenshots. Measure the actual content area, not the launcher's grid including gutters.

For reboot, distinguish normal process recreation from a deliberate Android force-stop (which can prevent broadcasts/jobs until the app is opened). Do not treat WorkManager's 15-minute minimum or HyperOS restrictions as proof that minute-by-minute updates are available in the background. Record any launcher or battery restriction separately, and check that clock, weather and other periodic templates resume as permitted.

For restoration, do not overwrite real personal data: use a disposable test profile and synthetic templates. Test at least one original provider and one 5×2 provider with different templates. If a restore ID collision is rejected, retain the catalog and collect the warning for investigation rather than clearing data. Old bitmap snapshots without template ownership are disposable and may be discarded; saved templates are not.

No GitHub Actions run is required. Build/test results must refer to this exact branch revision. G01 remains open until local build/tests and physical Xiaomi acceptance are recorded.
