# WireDog Auth for Android

A free app for two-factor (2FA) codes on Android phones and tablets from WireDog Technologies. No account, no server,
no analytics. The app has no internet permission, and the build fails if a library adds it.

## Build

You need JDK 17 or later and the Android SDK (platform 36). The app runs on Android 8.0 or later.

```
./gradlew :app:assembleDebug
```

For a signed release build, add these to `local.properties`, which is never committed:

```
signing.storeFile=/path/to/key.jks
signing.storePassword=...
signing.keyAlias=...
signing.keyPassword=...
```

### Using your own application ID

Change `applicationId` in `app/build.gradle.kts`, and give your version its own name and icon.

## Test

```
./gradlew :core:test
```

The tests read the same made-up backup and transfer files as the iOS app, so the two stay compatible.

## Sample data

Debug builds can show made-up codes without touching your own:

```
adb shell am start -S -n com.wiredog.authenticator/.app.MainActivity --es screen codes
```

The screens are `welcome`, `codes`, `add`, `edit`, `settings`, `backup` and `applock`.

## Layout

```
core/                 Kotlin with no UI: codes, storage, merge, backup, transfer, import
app/                  the app and its AutoFill service
docs/file-format.md   the file and transfer formats
scripts/              makes the logo file
```

## AutoFill

Android uses one AutoFill service at a time, so turning this one on replaces a password manager's. Chrome also needs
"Autofill using another service" turned on in its own settings. Websites are only trusted from known browsers.

## Security

Please report vulnerabilities privately: see [SECURITY.md](SECURITY.md).

## License

[GNU AGPL v3](LICENSE), with [additional terms](ADDITIONAL-TERMS.md). Third-party components are listed in
[ACKNOWLEDGMENTS.md](ACKNOWLEDGMENTS.md). Outside contributions are not accepted at this time.
