package app.xagefixer.xposed;

import android.util.Log;

import androidx.annotation.NonNull;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedModule;

/**
 * Vector / LSPosed (libxposed API 101) module that hooks {@code okhttp3.OkHttpClient$Builder#build}
 * inside the official Play Store X app ({@code com.twitter.android}) to unwrap
 * {@code TweetWithVisibilityResults} envelopes before X parses API JSON.
 */
public final class XAgeFixModule extends XposedModule {
    private static final String TARGET_PACKAGE = "com.twitter.android";

    @Override
    public void onPackageReady(@NonNull PackageReadyParam param) {
        if (!param.isFirstPackage() || !TARGET_PACKAGE.equals(param.getPackageName())) {
            return;
        }
        try {
            ClassLoader classLoader = param.getClassLoader();
            Class<?> builderClass = classLoader.loadClass("okhttp3.OkHttpClient$Builder");
            Method buildMethod = builderClass.getDeclaredMethod("build");
            hook(buildMethod).intercept(chain -> {
                AgeRestrictionFix.install(chain.getThisObject());
                return chain.proceed();
            });
            Log.i(AgeRestrictionFix.TAG, "Hooked okhttp3.OkHttpClient$Builder.build() in " + TARGET_PACKAGE);
        } catch (Throwable throwable) {
            Log.e(AgeRestrictionFix.TAG, "Failed to hook OkHttpClient.Builder.build()", throwable);
        }
    }
}
