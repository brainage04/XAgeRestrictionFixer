package app.xagefixer.xposed;

import android.util.Log;

import java.lang.reflect.Method;
import java.util.List;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Installs the reflective {@link VisibilityResultsInterceptor} as the outermost interceptor on
 * every {@code okhttp3.OkHttpClient.Builder} before {@code build()} copies the interceptor list.
 */
public final class AgeRestrictionFix {
    static final String TAG = "XAgeFix";

    private static final WeakHashMap<ClassLoader, Object> INTERCEPTORS = new WeakHashMap<>();
    private static final AtomicBoolean INSTALL_LOGGED = new AtomicBoolean();

    private AgeRestrictionFix() {}

    static synchronized Object interceptorFor(ClassLoader classLoader)
            throws ReflectiveOperationException {
        Object existing = INTERCEPTORS.get(classLoader);
        if (existing != null) {
            return existing;
        }
        Object created = VisibilityResultsInterceptor.createProxy(classLoader);
        INTERCEPTORS.put(classLoader, created);
        return created;
    }

    @SuppressWarnings("unchecked") // OkHttpClient.Builder.interceptors() returns List<Interceptor> reflectively
    public static void install(Object builder) {
        if (builder == null) {
            return;
        }
        try {
            Class<?> builderClass = builder.getClass();
            Method interceptorsMethod = builderClass.getMethod("interceptors");
            List<Object> interceptors = (List<Object>) interceptorsMethod.invoke(builder);
            if (interceptors == null) {
                return;
            }
            Object interceptor = interceptorFor(builderClass.getClassLoader());
            if (interceptors.contains(interceptor)) {
                return;
            }
            interceptors.add(0, interceptor);
            if (INSTALL_LOGGED.compareAndSet(false, true)) {
                Log.i(TAG, "Installed the response interceptor");
            }
        } catch (Throwable throwable) {
            Log.w(TAG, "Could not install the response interceptor", throwable);
        }
    }
}
