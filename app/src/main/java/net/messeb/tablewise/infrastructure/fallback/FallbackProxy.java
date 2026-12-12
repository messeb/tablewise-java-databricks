package net.messeb.tablewise.infrastructure.fallback;

import net.messeb.tablewise.infrastructure.fallback.Capability;
import net.messeb.tablewise.infrastructure.fallback.CapabilityRegistry.Provider;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Wraps a gateway so that every call goes to Databricks first (when configured) and to the local
 * implementation when Databricks fails. Each call is recorded in the {@link CapabilityRegistry}.
 */
public final class FallbackProxy {

    private static final Logger log = LoggerFactory.getLogger(FallbackProxy.class);

    private FallbackProxy() {}

    /**
     * @param primary Databricks implementation, or {@code null} to use only the local one
     * @param local local implementation, always required
     */
    public static <T> T create(Class<T> type, Capability capability, T primary, T local, boolean fallbackOnError,
            CapabilityRegistry registry) {
        InvocationHandler handler = (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return handleObjectMethod(proxy, method, args, type, capability);
            }
            if (primary == null) {
                Object result = invoke(local, method, args);
                registry.recordSuccess(capability, Provider.LOCAL);
                return result;
            }
            try {
                Object result = invoke(primary, method, args);
                registry.recordSuccess(capability, Provider.DATABRICKS);
                return result;
            } catch (RuntimeException e) {
                if (!fallbackOnError) {
                    registry.recordFailure(capability, e);
                    throw e;
                }
                log.warn("Databricks call {}.{} failed, using local fallback: {}", type.getSimpleName(), method.getName(), e.toString());
                registry.recordFallback(capability, e);
                Object result = invoke(local, method, args);
                registry.recordSuccess(capability, Provider.LOCAL);
                return result;
            }
        };
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler));
    }

    private static Object invoke(Object target, Method method, Object[] args) {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException re) {
                throw re;
            }
            if (cause instanceof Error err) {
                throw err;
            }
            throw new IllegalStateException(cause);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object handleObjectMethod(Object proxy, Method method, Object[] args, Class<?> type, Capability capability) {
        return switch (method.getName()) {
            case "toString" -> "FallbackProxy[" + type.getSimpleName() + ", " + capability + "]";
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            default -> throw new UnsupportedOperationException(method.getName());
        };
    }
}
