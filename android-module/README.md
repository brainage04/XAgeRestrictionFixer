# X Age Restriction Fixer Android Module (Vector / LSPosed)

A lightweight libxposed API 101 module (`app.xagefixer.xposed`) that unwraps
`TweetWithVisibilityResults` envelopes in X API JSON responses inside the official Play Store
X app (`com.twitter.android`).

Because the module runs dynamically through Vector / LSPosed without modifying X's APK:

- Official Play Store X stays untouched, so Play Store updates are not blocked by signature
  mismatch.
- No APK patching or re-signing of X is required.
- Google sign-in, push notifications, and existing X sessions work normally.

## How it works

1. `XAgeFixModule` hooks `okhttp3.OkHttpClient$Builder.build()` inside `com.twitter.android`.
   Current Play Store X builds ship OkHttp unobfuscated with those signatures. A future X
   update that renames or removes those OkHttp APIs would require updating the module.
2. `AgeRestrictionFix.install()` prepends one cached reflective `okhttp3.Interceptor` proxy
   (bound against X's own classloader) to every `OkHttpClient.Builder` before `build()` copies
   the interceptor list.
3. `VisibilityResultsInterceptor` checks that the host is `x.com` or `twitter.com` (or a
   subdomain), the response carries a JSON body without residual `Content-Encoding`, and the
   decompressed payload is at most 16 MiB (using bounded `Response.peekBody` for unknown-length
   chunked and transparently decoded gzip responses). Bodies containing
   `TweetWithVisibilityResults` are rewritten via `JsonNormalizer` before X parses them.

## Install and enable

Requires a rooted Android device (API 26+) running **Vector** or **LSPosed** with libxposed
API 101 support.

1. Build or download a signed module APK:
   - For local testing on your own device, build `app-debug.apk`
     (`android-module/app/build/outputs/apk/debug/app-debug.apk`).
   - For distributed builds and consistent in-place upgrades (`adb install -r`), sign
     `app-release.apk` with a stable release keystore (see [Release signing](#release-signing)).
2. Install the module APK:

   ```sh
   adb install -r app-debug.apk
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

To troubleshoot when the interceptor is installed but no responses are rewritten, enable
opt-in candidate logging:

```sh
adb shell setprop log.tag.XAgeFix DEBUG
```

That logs each candidate response's host, encoded path, content type, and declared content
length. It never logs response bodies, authentication headers, or query parameters. Reset it
with `adb shell setprop log.tag.XAgeFix INFO`.

## Build and test

Requires JDK 21 and an Android SDK (`ANDROID_HOME` or `android-module/local.properties`):

```sh
cd android-module
./gradlew --no-daemon :app:testDebugUnitTest :app:lintVitalRelease :app:assembleDebug :app:assembleRelease
```

On Windows, run `gradlew.bat` with the same tasks.

### Release signing

Without signing credentials, `:app:assembleRelease` produces an unsigned APK
(`android-module/app/build/outputs/apk/release/app-release-unsigned.apk`). To produce a
signed `app-release.apk` that supports in-place upgrades across machines, provide your
keystore via environment variables or `android-module/local.properties`:

- `XAGEFIX_STORE_FILE` (or `storeFile`)
- `XAGEFIX_STORE_PASSWORD` (or `storePassword`)
- `XAGEFIX_KEY_ALIAS` (or `keyAlias`)
- `XAGEFIX_KEY_PASSWORD` (or `keyPassword`)
