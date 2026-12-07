# Building QuickSense

Needs JDK 17, the Android SDK (platform 36, build-tools 35) and Gradle 8.11 (or the included wrapper).

    gradle :app:assembleRelease -PQS_STORE_PASSWORD=... -PQS_KEY_ALIAS=... -PQS_KEY_PASSWORD=...

Put your own keystore at `keys/quicksense.keystore`. The original signing key is not part of the source. An APK signed with another key installs as a separate app and cannot update the original.
`app/google-services.json` is also not included. Without it the app builds without Firebase analytics and crash reports.

## Replacing jump3r (LGPL relinking)
QuickSense uses the library jump3r (LGPL 2.1+) for MP3 recording. Its Gradle line is `implementation 'de.sciss:jump3r:1.0.5'` in `app/build.gradle`. In the built APK its classes are inside `classes.dex`, kept with their original names (`de.sciss.jump3r.**`, see `app/proguard-rules.pro`).
To use a modified jump3r: build your modified jump3r as a jar (source in `third_party/jump3r/jump3r-1.0.5-sources.jar`), put it at `app/libs/jump3r-modified.jar`, change the Gradle line to `implementation files('libs/jump3r-modified.jar')`, and rebuild with the command above. Your modified library then replaces the original in the new APK.
