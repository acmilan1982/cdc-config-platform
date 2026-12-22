package com.bsoft.cdcconfig.largescreen.stats.kafka;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * 循环安全的异常原因链检查工具：处理框架包装异常与自引用 cause，
 * 按注入点、类型与命中次数判定故障来源，并区分验证代码自身的失败。
 */
public final class A03ExceptionChain {

    private static final int MAX_DEPTH = 32;

    private A03ExceptionChain() {
    }

    public static List<Throwable> chain(Throwable root) {
        if (root == null) {
            return Collections.emptyList();
        }
        List<Throwable> result = new ArrayList<>();
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<Throwable, Boolean>());
        Throwable current = root;
        while (current != null && result.size() < MAX_DEPTH && visited.add(current)) {
            result.add(current);
            Throwable next;
            try {
                next = current.getCause();
            } catch (RuntimeException e) {
                break;
            }
            current = next;
        }
        return result;
    }

    public static String describe(Throwable root) {
        List<Throwable> chain = chain(root);
        if (chain.isEmpty()) {
            return "<none>";
        }
        StringBuilder sb = new StringBuilder();
        for (Throwable item : chain) {
            if (sb.length() > 0) {
                sb.append(" -> ");
            }
            sb.append(item.getClass().getSimpleName());
        }
        Throwable last = chain.get(chain.size() - 1);
        if (last != null) {
            try {
                Throwable cause = last.getCause();
                if (cause != null && !chain.contains(cause)) {
                    sb.append(" -> (chain truncated or cyclic)");
                }
            } catch (RuntimeException ignored) {
                // 忽略异常链读取失败
            }
        }
        return sb.toString();
    }

    public static Throwable rootCause(Throwable root) {
        List<Throwable> chain = chain(root);
        return chain.isEmpty() ? null : chain.get(chain.size() - 1);
    }

    public static boolean containsType(Throwable root, Class<? extends Throwable> type) {
        if (type == null) {
            return false;
        }
        for (Throwable item : chain(root)) {
            if (type.isInstance(item)) {
                return true;
            }
        }
        return false;
    }

    public static int countType(Throwable root, Class<? extends Throwable> type) {
        if (type == null) {
            return 0;
        }
        int count = 0;
        for (Throwable item : chain(root)) {
            if (type.isInstance(item)) {
                count++;
            }
        }
        return count;
    }

    public static boolean containsClassName(Throwable root, String simpleClassName) {
        if (simpleClassName == null) {
            return false;
        }
        for (Throwable item : chain(root)) {
            if (simpleClassName.equals(item.getClass().getSimpleName())) {
                return true;
            }
        }
        return false;
    }

    public static int countClassName(Throwable root, String simpleClassName) {
        if (simpleClassName == null) {
            return 0;
        }
        int count = 0;
        for (Throwable item : chain(root)) {
            if (simpleClassName.equals(item.getClass().getSimpleName())) {
                count++;
            }
        }
        return count;
    }

    public static int injectedFaultHits(Throwable root) {
        return countType(root, A03MyBatisFaultInterceptor.InjectedFaultException.class);
    }

    public static boolean isVerificationFailure(Throwable root) {
        for (Throwable item : chain(root)) {
            if (item instanceof AssertionError) {
                return true;
            }
            if (item.getClass().getName().startsWith("org.opentest4j.")) {
                return true;
            }
        }
        return false;
    }

    public static boolean isInjectedFaultOnly(Throwable root, int expectedHits) {
        if (root == null || expectedHits < 1) {
            return false;
        }
        for (Throwable item : chain(root)) {
            if (item instanceof Error) {
                return false;
            }
        }
        return injectedFaultHits(root) == expectedHits;
    }
}
