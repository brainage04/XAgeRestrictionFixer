package app.xagefixer.xposed;

import static app.xagefixer.xposed.AgeRestrictionFix.TAG;

import android.util.Log;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;

/**
 * Dynamic OkHttp Interceptor bound reflectively to the target app's OkHttp classes so the module
 * carries no OkHttp runtime dependency and runs inside the official X app process.
 */
final class VisibilityResultsInterceptor implements InvocationHandler {
    static final long MAX_BODY_BYTES = 16L * 1024 * 1024;

    private static final byte[] MARKER =
            "TweetWithVisibilityResults".getBytes(StandardCharsets.US_ASCII);

    private final OkHttpBindings ok;

    private VisibilityResultsInterceptor(OkHttpBindings ok) {
        this.ok = ok;
    }

    static Object createProxy(ClassLoader classLoader) throws ReflectiveOperationException {
        OkHttpBindings ok = new OkHttpBindings(classLoader);
        return Proxy.newProxyInstance(
                classLoader,
                new Class<?>[] {ok.interceptorClass},
                new VisibilityResultsInterceptor(ok));
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        String name = method.getName();
        if ("equals".equals(name) && args != null && args.length == 1) {
            return proxy == args[0];
        }
        if ("hashCode".equals(name) && (args == null || args.length == 0)) {
            return System.identityHashCode(proxy);
        }
        if ("toString".equals(name) && (args == null || args.length == 0)) {
            return "XAgeFixVisibilityResultsInterceptor";
        }
        if ("intercept".equals(name) && args != null && args.length == 1) {
            try {
                return intercept(args[0]);
            } catch (InvocationTargetException e) {
                throw e.getTargetException();
            }
        }
        throw new UnsupportedOperationException("Unexpected interceptor call: " + name);
    }

    private Object intercept(Object chain) throws Throwable {
        Object request = ok.chainRequest.invoke(chain);
        Object response = ok.chainProceed.invoke(chain, request);

        boolean candidate;
        try {
            candidate = isCandidate(response);
        } catch (Throwable throwable) {
            Log.w(TAG, "Could not inspect a response", throwable);
            return response;
        }
        if (!candidate) {
            return response;
        }

        // Peek at most MAX_BODY_BYTES + 1 bytes so unknown-length chunked or transparently
        // decompressed gzip bodies stay bounded and remain intact when they exceed the limit.
        // Close the original body if peeking throws so failed decodes do not leak the connection.
        Object body = ok.responseBody.invoke(response);
        byte[] raw;
        try {
            Object peeked = ok.responsePeekBody.invoke(response, MAX_BODY_BYTES + 1L);
            raw = (byte[]) ok.bodyBytes.invoke(peeked);
        } catch (Throwable throwable) {
            Throwable primary = unwrap(throwable);
            try {
                ok.bodyClose.invoke(body);
            } catch (Throwable closeError) {
                primary.addSuppressed(unwrap(closeError));
            }
            throw primary;
        }
        if (raw.length > MAX_BODY_BYTES) {
            return response;
        }

        byte[] rewritten = rewrite(raw);
        if (rewritten == raw) {
            return response;
        }

        Object contentType = ok.bodyContentType.invoke(body);
        ok.bodyClose.invoke(body);

        Object newBody = ok.bodyCreate.invoke(null, contentType, rewritten);
        Object builder = ok.responseNewBuilder.invoke(response);
        ok.responseBuilderBody.invoke(builder, newBody);
        ok.responseBuilderHeader.invoke(
                builder, "Content-Length", Integer.toString(rewritten.length));
        Object req = ok.responseRequest.invoke(response);
        Object url = ok.requestUrl.invoke(req);
        String host = (String) ok.urlHost.invoke(url);
        String path = (String) ok.urlEncodedPath.invoke(url);
        Log.i(TAG, "Unwrapped age-restricted posts in " + host + path
                + " (" + raw.length + " -> " + rewritten.length + " bytes)");
        return ok.responseBuilderBuild.invoke(builder);
    }

    private boolean isCandidate(Object response) throws ReflectiveOperationException {
        Object req = ok.responseRequest.invoke(response);
        Object url = ok.requestUrl.invoke(req);
        String host = (String) ok.urlHost.invoke(url);
        if (host == null || !isXHost(host)) {
            return false;
        }
        Object body = ok.responseBody.invoke(response);
        if (body == null || !hasBody(response, req)) {
            return false;
        }
        Object contentType = ok.bodyContentType.invoke(body);
        if (contentType == null) {
            return false;
        }
        String subtype = (String) ok.mediaTypeSubtype.invoke(contentType);
        if (subtype == null || !subtype.contains("json")) {
            return false;
        }
        String encoding = (String) ok.responseHeader.invoke(response, "Content-Encoding");
        if (encoding != null && !encoding.equalsIgnoreCase("identity")) {
            return false;
        }
        long length = (Long) ok.bodyContentLength.invoke(body);
        if (Log.isLoggable(TAG, Log.DEBUG)) {
            String path = (String) ok.urlEncodedPath.invoke(url);
            Log.d(TAG, "Candidate " + host + path + " type=" + contentType + " length=" + length);
        }
        return length <= MAX_BODY_BYTES;
    }

    private boolean hasBody(Object response, Object request) throws ReflectiveOperationException {
        int code = (Integer) ok.responseCode.invoke(response);
        String method = (String) ok.requestMethod.invoke(request);
        return !"HEAD".equals(method)
                && (code < 100 || code >= 200) && code != 204 && code != 304;
    }

    static boolean isXHost(String host) {
        return host.equals("x.com") || host.endsWith(".x.com")
                || host.equals("twitter.com") || host.endsWith(".twitter.com");
    }

    static byte[] rewrite(byte[] raw) {
        if (indexOf(raw, MARKER) < 0) {
            return raw;
        }
        try {
            String text = new String(raw, StandardCharsets.UTF_8);
            String normalized = JsonNormalizer.normalize(text);
            return normalized == text ? raw : normalized.getBytes(StandardCharsets.UTF_8);
        } catch (Throwable throwable) {
            Log.w(TAG, "Could not rewrite a response", throwable);
            return raw;
        }
    }

    private static Throwable unwrap(Throwable throwable) {
        if (throwable instanceof InvocationTargetException && throwable.getCause() != null) {
            return throwable.getCause();
        }
        return throwable;
    }

    private static int indexOf(byte[] haystack, byte[] needle) {
        outer:
        for (int start = 0; start <= haystack.length - needle.length; start += 1) {
            for (int offset = 0; offset < needle.length; offset += 1) {
                if (haystack[start + offset] != needle[offset]) {
                    continue outer;
                }
            }
            return start;
        }
        return -1;
    }

    private static final class OkHttpBindings {
        final Class<?> interceptorClass;
        final Method chainRequest;
        final Method chainProceed;
        final Method responseRequest;
        final Method responseCode;
        final Method responseBody;
        final Method responsePeekBody;
        final Method responseHeader;
        final Method responseNewBuilder;
        final Method requestUrl;
        final Method requestMethod;
        final Method urlHost;
        final Method urlEncodedPath;
        final Method bodyContentType;
        final Method bodyContentLength;
        final Method bodyBytes;
        final Method bodyClose;
        final Method bodyCreate;
        final Method mediaTypeSubtype;
        final Method responseBuilderBody;
        final Method responseBuilderHeader;
        final Method responseBuilderBuild;

        OkHttpBindings(ClassLoader cl) throws ReflectiveOperationException {
            interceptorClass = cl.loadClass("okhttp3.Interceptor");
            Class<?> chainClass = cl.loadClass("okhttp3.Interceptor$Chain");
            Class<?> requestClass = cl.loadClass("okhttp3.Request");
            Class<?> responseClass = cl.loadClass("okhttp3.Response");
            Class<?> responseBuilderClass = cl.loadClass("okhttp3.Response$Builder");
            Class<?> responseBodyClass = cl.loadClass("okhttp3.ResponseBody");
            Class<?> mediaTypeClass = cl.loadClass("okhttp3.MediaType");
            Class<?> httpUrlClass = cl.loadClass("okhttp3.HttpUrl");

            chainRequest = chainClass.getMethod("request");
            chainProceed = chainClass.getMethod("proceed", requestClass);
            responseRequest = responseClass.getMethod("request");
            responseCode = responseClass.getMethod("code");
            responseBody = responseClass.getMethod("body");
            responsePeekBody = responseClass.getMethod("peekBody", long.class);
            responseHeader = responseClass.getMethod("header", String.class);
            responseNewBuilder = responseClass.getMethod("newBuilder");
            requestUrl = requestClass.getMethod("url");
            requestMethod = requestClass.getMethod("method");
            urlHost = httpUrlClass.getMethod("host");
            urlEncodedPath = httpUrlClass.getMethod("encodedPath");
            bodyContentType = responseBodyClass.getMethod("contentType");
            bodyContentLength = responseBodyClass.getMethod("contentLength");
            bodyBytes = responseBodyClass.getMethod("bytes");
            bodyClose = responseBodyClass.getMethod("close");
            bodyCreate = responseBodyClass.getMethod("create", mediaTypeClass, byte[].class);
            mediaTypeSubtype = mediaTypeClass.getMethod("subtype");
            responseBuilderBody = responseBuilderClass.getMethod("body", responseBodyClass);
            responseBuilderHeader = responseBuilderClass.getMethod("header", String.class, String.class);
            responseBuilderBuild = responseBuilderClass.getMethod("build");
        }
    }
}
