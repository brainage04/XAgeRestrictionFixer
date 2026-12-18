package app.xagefixer.xposed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.Collections;

import okhttp3.Interceptor;
import okhttp3.OkHttpClient;

import org.junit.Test;

public final class AgeRestrictionFixTest {
    private static final Interceptor APP_INTERCEPTOR = chain -> chain.proceed(chain.request());

    @Test
    public void installsTheInterceptorFirstAndOnlyOnce() throws Exception {
        OkHttpClient.Builder builder = new OkHttpClient.Builder().addInterceptor(APP_INTERCEPTOR);

        AgeRestrictionFix.install(builder);
        AgeRestrictionFix.install(builder);

        Object expected = AgeRestrictionFix.interceptorFor(OkHttpClient.Builder.class.getClassLoader());
        assertEquals(2, builder.interceptors().size());
        assertSame(expected, builder.interceptors().get(0));
        assertSame(APP_INTERCEPTOR, builder.interceptors().get(1));
    }

    @Test
    public void derivedBuildersDoNotStackTheInterceptor() throws Exception {
        OkHttpClient.Builder builder = new OkHttpClient.Builder().addInterceptor(APP_INTERCEPTOR);
        AgeRestrictionFix.install(builder);
        OkHttpClient client = builder.build();

        OkHttpClient.Builder derived = client.newBuilder();
        AgeRestrictionFix.install(derived);
        OkHttpClient derivedClient = derived.build();

        Object expected = AgeRestrictionFix.interceptorFor(OkHttpClient.Builder.class.getClassLoader());
        assertEquals(2, derivedClient.interceptors().size());
        assertSame(expected, derivedClient.interceptors().get(0));
        assertEquals(Collections.emptyList(), derivedClient.networkInterceptors());
    }

    @Test
    public void neverThrows() {
        AgeRestrictionFix.install(null);
        AgeRestrictionFix.install("not-a-builder");
    }
}
