# X Age Restriction Fixer Android Module (Vector / LSPosed)

A lightweight libxposed API 101 module (`app.xagefixer.xposed`) that unwraps
`TweetWithVisibilityResults` envelopes in X API JSON responses inside the official Play Store
X app (`com.twitter.android`).

Because the hook attaches dynamically at runtime through Vector / LSPosed:

- Official Play Store X stays untouched and auto-updates continue to work.
- No APK re-signing, patching, or keystore management is required.
- Google sign-in, push notifications, and existing sessions work normally.

## How it works

1. `XAgeFixModule` hooks `okhttp3.OkHttpClient$Builder.build()` inside `com.twitter.android`
   (X ships OkHttp unobfuscated).
2. `AgeRestrictionFix.install()` prepends one cached reflective `okhttp3.Interceptor` proxy
   (bound against X's own classloader) to every `OkHttpClient.Builder` before `build()` copies
   the interceptor list.
3. `VisibilityResultsInterceptor` checks that the host is `x.com` or `twitter.com` (or a
   subdomain), the response carries an uncompressed JSON body under 16 MiB, and the body
   contains `TweetWithVisibilityResults`. Matching responses are rewritten via `JsonNormalizer`
   before X parses them.

## Install and enable

Requires a rooted Android device (API 26+) running **Vector** or **LSPosed** with libxposed
API 101 support.

1. Build or download `app-release.apk` (`android-module/app/build/outputs/apk/release/app-release.apk`).
2. Install the module APK:

   ```sh
   adb install -r app-release.apk
   ```

3. Enable the module and scope it to X (`com.twitter.android`):
   - In **Vector / LSPosed Manager**: enable **X Age Restriction Fixer** and verify **X**
     (`com.twitter.android`) is checked.
   - Or via Vector CLI as root:

     ```sh
     /data/adb/lspd/cli modules enable app.xagefixer.xposed
     /data/adb/lspd/cli scope set app.xagefixer.xposed com.twitter.android/0
     ```

4. Force-stop and reopen X (`adb shell am force-stop com.twitter.android`).

## Verify in logcat

```sh
adb logcat -s XAgeFix
```

Expected lines on X startup and when opening an affected post:

- `Hooked okhttp3.OkHttpClient$Builder.build() in com.twitter.android`
- `Installed the response interceptor`
- `Unwrapped age-restricted posts in api.x.com/...`

## Build and test

Requires JDK 21 and an Android SDK (`ANDROID_HOME` or `android-module/local.properties`):

```sh
cd android-module
./gradlew --no-daemon :app:testDebugUnitTest :app:assembleRelease
```
