/*
 * Copyright 2026 Danil.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.crodar.localaiagent.service.toolchain.validation;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Formatting of parser diagnostics, shared by all validators.
 *
 * <p>Two diagnostic families are handled by the same code path: CSL diagnostics
 * of markup parsers ({@code getSeverity()} / {@code getDescription()}) and
 * {@code javax.tools.Diagnostic} instances of the Java compiler
 * ({@code getKind()} / {@code getMessage(Locale)}). The concrete implementation
 * classes are not public (the compiler hands out an internal package-private
 * subclass), so every accessor is resolved through the class hierarchy and used
 * only through a public declaring type; resolving it on the implementation type
 * itself would make the reflective call inaccessible at runtime. Resolved
 * accessors are cached per diagnostic class, which matters for project-wide
 * scans over hundreds of files.</p>
 *
 * @author Danil
 */
final class DiagnosticFormat {

    private static final Object[] NO_ARGUMENTS = new Object[0];

    private static final Map<Class<?>, Accessors> ACCESSOR_CACHE = new ConcurrentHashMap<>();

    private DiagnosticFormat() {
    }

    /**
     * Reflective accessors of one diagnostic class; {@code null} means the
     * member does not exist in this diagnostic family and is skipped.
     *
     * @param start accessor of the start offset
     * @param end accessor of the end offset
     * @param severityOrKind severity (CSL) or kind (JDK) accessor
     * @param description description accessor (CSL)
     * @param messageLocale {@code getMessage(Locale)} accessor (JDK)
     * @param message no-arg {@code getMessage()} accessor (JDK fallback)
     */
    private record Accessors(Method start, Method end, Method severityOrKind,
                             Method description, Method messageLocale, Method message) {

        static Accessors of(Class<?> type) {
            return new Accessors(
                    find(type, "getStartPosition", null),
                    find(type, "getEndPosition", null),
                    firstFound(type, "getSeverity", "getKind"),
                    find(type, "getDescription", null),
                    find(type, "getMessage", Locale.class),
                    find(type, "getMessage", null));
        }
    }

    /**
     * Appends formatted problems for all diagnostics of one family. Null
     * elements are skipped, the per-file cap is enforced (and stops the whole
     * loop), and a diagnostic that cannot be read degrades to an "unknown"
     * entry instead of failing the whole file.
     *
     * @param diagnostics diagnostics to format, may be {@code null}
     * @param sink accumulator to append problems to
     */
    static void appendAll(Iterable<?> diagnostics, ValidationSink sink) {
        if (diagnostics == null) {
            return;
        }
        for (Object diagnostic : diagnostics) {
            if (diagnostic == null) {
                continue;
            }
            if (sink.capReached()) {
                break;
            }
            try {
                sink.addProblem(format(diagnostic));
            } catch (Throwable ex) {
                sink.addProblem("offset ?-? [unknown]: %s".formatted(diagnostic));
            }
        }
    }

    /**
     * Formats a single diagnostic of either family.
     *
     * @param diagnostic diagnostic instance
     * @return problem description with character offsets into the file
     * @throws Exception if an available accessor cannot be invoked
     */
    static String format(Object diagnostic) throws Exception {
        Accessors accessors = ACCESSOR_CACHE.computeIfAbsent(diagnostic.getClass(), Accessors::of);
        long start = number(accessors.start(), diagnostic);
        long end = number(accessors.end(), diagnostic);
        Object kind = value(accessors.severityOrKind(), diagnostic);

        String message = text(accessors.description(), diagnostic, NO_ARGUMENTS);
        if (message == null) {
            // javax.tools.Diagnostic.getMessage(Locale); null locale = default locale
            message = text(accessors.messageLocale(), diagnostic, new Object[]{null});
        }
        if (message == null) {
            message = text(accessors.message(), diagnostic, NO_ARGUMENTS);
        }
        return "offset %d-%d [%s]: %s".formatted(start, end, kind, message);
    }

    /**
     * Invokes a member resolved through the public part of the class hierarchy
     * of the given instance. Used for members of parser results, whose concrete
     * implementation classes are not public either.
     *
     * @param target instance to invoke the member on
     * @param name simple name of the member
     * @param arguments arguments to pass to the member, never {@code null}
     * @param parameterType parameter type of the member, {@code null} for a
     * no-argument member
     * @return the value returned by the member
     * @throws NoSuchMethodException if no public declaring type provides the member
     * @throws Exception if the member cannot be invoked
     */
    static Object invokeMember(Object target, String name, Object[] arguments, Class<?> parameterType) throws Exception {
        Method method = find(target.getClass(), name, parameterType);
        if (method == null) {
            throw new NoSuchMethodException(name);
        }
        return method.invoke(target, arguments);
    }

    /**
     * Finds a member declared by a public type in the hierarchy of {@code type},
     * walking superclasses and their interfaces.
     *
     * @param type starting class of the lookup
     * @param name simple name of the member
     * @param parameterType parameter type of the member, {@code null} for a
     * no-argument member
     * @return the accessible member, or {@code null} if none of the public
     * declaring types provides it
     */
    private static Method find(Class<?> type, String name, Class<?> parameterType) {
        Class<?>[] parameterTypes = parameterType == null ? new Class<?>[0] : new Class<?>[]{parameterType};
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            Method method = publicMember(current, name, parameterTypes);
            if (method != null) {
                return method;
            }
            // A public interface may declare the member even when the concrete
            // implementation class is not public; invoking through it dispatches
            // virtually to the implementation.
            for (Class<?> implemented : current.getInterfaces()) {
                method = publicMember(implemented, name, parameterTypes);
                if (method != null) {
                    return method;
                }
            }
        }
        return null;
    }

    /**
     * @param type type to look the member up in
     * @param name simple name of the member
     * @param parameterTypes parameter types of the member
     * @return the member, or {@code null} when {@code type} is not public or does
     * not declare the member
     */
    private static Method publicMember(Class<?> type, String name, Class<?>[] parameterTypes) {
        if (!Modifier.isPublic(type.getModifiers())) {
            return null;
        }
        try {
            return type.getMethod(name, parameterTypes);
        } catch (NoSuchMethodException | SecurityException ex) {
            return null;
        }
    }

    /**
     * @param type starting class of the lookup
     * @param names simple names of the members to try, in order of preference
     * @return the first accessible member found, or {@code null}
     */
    private static Method firstFound(Class<?> type, String... names) {
        for (String name : names) {
            Method method = find(type, name, null);
            if (method != null) {
                return method;
            }
        }
        return null;
    }

    private static long number(Method method, Object diagnostic) throws Exception {
        Object value = value(method, diagnostic);
        return value instanceof Number number ? number.longValue() : -1L;
    }

    private static Object value(Method method, Object diagnostic) throws Exception {
        return method == null ? null : method.invoke(diagnostic, NO_ARGUMENTS);
    }

    private static String text(Method method, Object diagnostic, Object[] arguments) throws Exception {
        if (method == null) {
            return null;
        }
        Object value = method.invoke(diagnostic, arguments);
        return value == null ? null : String.valueOf(value);
    }
}