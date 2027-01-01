# Iron Log — Android app

Wraps `../index.html` in a WebView and adds native notifications:

- **Workout reminder** on your training days — which workout (A/B) and the weights for each lift.
- **Rest timer** — tap a set number on the Today tab; the phone buzzes when rest is over, even with the screen off.
- **Meal reminders** — breakfast, lunch, pre/post-workout and dinner, with protein/calorie targets from your bodyweight.

Configure everything in the app's **Plan** tab.

## Build

Requires JDK 17 and the Android SDK (platform 34).

```sh
cd android
echo "sdk.dir=$ANDROID_HOME" > local.properties
./gradlew assembleRelease
# -> app/build/outputs/apk/release/app-release.apk
```

Without `IRONLOG_KEYSTORE*` env vars the APK is signed with the local debug key. Android only installs an
update over an existing install if it is signed with the same key, so use a fixed keystore for long-term use
(otherwise: Admin → Export Backup, uninstall, install, Import Backup).
