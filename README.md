# X Age Restriction Fixer

Some posts on X never show their picture, GIF or video. Instead you get an age-restricted
placeholder, even though you have already confirmed your age and the same post opens fine
elsewhere. This fixes that, in Chrome and in the Android app.

It does not unlock anything you do not already have access to. It does not touch your
account, your login, or X's servers: it repairs the data shape X's own page or app receives,
so X's normal media players can run.

See [PRIVACY.md](./PRIVACY.md) for the privacy policy.

## Install in Chrome

Install it from the
[Chrome Web Store](https://chromewebstore.google.com/detail/x-age-restriction-fixer/oblgbmaagbacpaelmackcdmpklkmdjag),
then open, or reload, x.com.

To install it by hand instead, which takes about a minute:

1. Download `x-age-restriction-fixer-<version>.zip` from the newest extension release on the
   [Releases](https://github.com/brainage04/XAgeRestrictionFixer/releases) page, and unzip it
   somewhere you will keep it.
2. In Chrome, type `chrome://extensions` in the address bar and press Enter.
3. Turn on **Developer mode** with the switch in the top-right corner.
4. Drag the unzipped folder onto that page. The extension appears in the list, switched on.
5. Open, or reload, x.com.

There is nothing else to configure: no account, no settings, no permissions to grant.
To remove it later, click **Remove** on the same page.

## Install in the Android app

There is no Play Store install for the Android module. On a rooted Android device running
[Vector](https://github.com/JingMatrix/LSPosed) or LSPosed (libxposed API 101), install the
module APK from this repo (`android-module/`), enable it, and scope it to the official
Play Store X app (`com.twitter.android`). Official Play Store updates and Google sign-in keep
working because X itself is never modified or re-signed. Full instructions are in
[android-module/README.md](android-module/README.md).

If that is more than you want to do, use X in a browser with the extension above instead; it
fixes the same thing.

## For developers

### Development

The development tooling requires Node.js `^20.19.0`, `^22.13.0`, or `>=24`.

Install the development dependencies and run the lint and formatting checks with:

```sh
npm install
npm run check
```

Run the tests with `npm test`.

Use `npm run lint`, `npm run format:check` or `npm test` to run one check independently. Run
`npm run format` to apply Prettier formatting.

The extension itself has no build step. After editing files, reload the unpacked extension
in `chrome://extensions`, or run:

```sh
npm run reload:extension
```

That helper requires Chrome to already be running with `--remote-debugging-port=9222`.

For manual debugging, `npm run compare:x-dom -- label=https://x.com/user/status/123`
captures a compact DOM snapshot for one or more direct status URLs. It does not include
bundled test cases or navigate anywhere unless you provide URLs.

To build the Chrome Web Store upload package, run:

```sh
npm run build:zip
```

This writes `dist/x-age-restriction-fixer-1.0.1.zip` with only the runtime extension files.

To regenerate the Chrome Web Store listing images, run:

```sh
npm run render:store-assets
```

That command uses local headless Chrome to render the sanitized listing pages in
`store-assets/`.

### Android module

`android-module/` is a libxposed API 101 module (`app.xagefixer.xposed`) for Vector and LSPosed
that hooks `okhttp3.OkHttpClient.Builder.build()` inside the official Play Store X app
(`com.twitter.android`). It attaches a reflective OkHttp interceptor that applies the same
`TweetWithVisibilityResults` normalization to X's API responses before the app parses them,
leaving X's native media renderers in control and keeping Play Store updates intact.

```sh
npm run build:android   # unit-test, lint, and build the Android module
```

Without release signing properties, `:app:assembleRelease` writes an unsigned APK to
`android-module/app/build/outputs/apk/release/app-release-unsigned.apk` (use `:app:assembleDebug`
for local testing, or configure a release keystore for signed `app-release.apk` builds). See
[android-module/README.md](android-module/README.md) for signing, installing, enabling via Vector
CLI or manager UI, and checking `adb logcat -s XAgeFix`.

### How it works

- Runs only on `x.com` and `twitter.com` in the browser extension.
- Runs at `document_start` in the browser extension.
- Runs only on responses from `x.com` and `twitter.com` hosts inside the official
  `com.twitter.android` app in the Android module.
- Converts `TweetWithVisibilityResults` wrappers into the wrapped `Tweet` objects before X
  consumes API JSON.
- Lets X render media with its own native components.
- Does not add custom media cards, video controls, or diagnostic popups.
- Does not store or display cookies, auth headers, request bodies, or API payloads.

### Files

- `manifest.json`: Chrome Manifest V3 manifest.
- `src/page-probe.js`: Browser main-world API normalization.
- `icons/`: Extension icon source and generated PNG assets.
- `scripts/build-extension-zip.js`: Chrome Web Store ZIP builder.
- `scripts/compare-x-dom.js`: Optional CDP helper for manually comparing direct status DOM
  snapshots.
- `scripts/render-store-assets.js`: Local Chrome renderer for Web Store listing images.
- `scripts/reload-extension.js`: Chrome DevTools Protocol helper for reloading the unpacked
  extension.
- `store-assets/`: Sanitized listing captures, editable listing pages, and generated Chrome
  Web Store images.
- `android-module/app/src/main/java/app/xagefixer/xposed/`: the Vector/LSPosed module
  (`XAgeFixModule`, `AgeRestrictionFix`, reflective `VisibilityResultsInterceptor`, and
  `JsonNormalizer`).
- `android-module/app/src/test/java/app/xagefixer/xposed/`: JUnit tests running against a real
  OkHttp client and local `MockWebServer`.
- `android-module/`: Gradle project for the libxposed API 101 Android module APK.
