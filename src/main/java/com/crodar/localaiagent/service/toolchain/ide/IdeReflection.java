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
package com.crodar.localaiagent.service.toolchain.ide;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Small reflection bridge for optional NetBeans modules.
 *
 * <p>The module declares the required NetBeans dependencies, while this bridge
 * keeps the source compatible with IDE classpaths that do not yet contain those
 * modules. Calls are made through public API types whenever possible.</p>
 */
final class IdeReflection {

    private IdeReflection() {
    }

    /**
     * Loads a class using the context class loader, then the module loader.
     *
     * @param className fully qualified class name
     * @return loaded class
     * @throws ClassNotFoundException if the module is unavailable
     */
    static Class<?> load(String className) throws ClassNotFoundException {
        ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
        if (contextLoader != null) {
            try {
                return Class.forName(className, true, contextLoader);
            } catch (ClassNotFoundException ignored) {
                // Try the module loader below.
            }
        }
        ClassLoader moduleLoader = IdeReflection.class.getClassLoader();
        if (moduleLoader != null && moduleLoader != contextLoader) {
            try {
                return Class.forName(className, true, moduleLoader);
            } catch (ClassNotFoundException ignored) {
                // Try the system loader below.
            }
        }
        ClassLoader systemLoader = ClassLoader.getSystemClassLoader();
        if (systemLoader != null && systemLoader != contextLoader && systemLoader != moduleLoader) {
            try {
                return Class.forName(className, true, systemLoader);
            } catch (ClassNotFoundException ignored) {
                // Use the default loader for the final diagnostic.
            }
        }
        return Class.forName(className);
    }

    /**
     * Loads a class through the class loader of an anchor class.
     *
     * @param className fully qualified class name
     * @param anchor class whose loader can see the requested class
     * @return loaded class
     * @throws ClassNotFoundException if the class cannot be loaded
     */
    static Class<?> load(String className, Class<?> anchor) throws ClassNotFoundException {
        if (anchor != null) {
            ClassLoader anchorLoader = anchor.getClassLoader();
            if (anchorLoader != null) {
                try {
                    return Class.forName(className, true, anchorLoader);
                } catch (ClassNotFoundException ignored) {
                    // Fall back to the regular loaders below.
                }
            }
        }
        return load(className);
    }

    /**
     * Invokes a static method on a public API type.
     *
     * @param type API class
     * @param name method name
     * @param args method arguments
     * @return invocation result
     * @throws Exception if the method cannot be found or invoked
     */
    static Object invokeStatic(Class<?> type, String name, Object... args) throws Exception {
        return invoke(type, null, name, args);
    }

    /**
     * Invokes a method on an object using its concrete class.
     *
     * @param target target object
     * @param name method name
     * @param args method arguments
     * @return invocation result
     * @throws Exception if the method cannot be found or invoked
     */
    static Object invoke(Object target, String name, Object... args) throws Exception {
        if (target == null) {
            throw new IllegalArgumentException("Target is null");
        }
        return invoke(target.getClass(), target, name, args);
    }

    /**
     * Invokes a method through an explicit API type.
     *
     * @param type public API type
     * @param target target object, or {@code null} for a static method
     * @param name method name
     * @param args method arguments
     * @return invocation result
     * @throws Exception if the method cannot be found or invoked
     */
    static Object invoke(Class<?> type, Object target, String name, Object... args) throws Exception {
        Object[] arguments = args == null ? new Object[0] : args;
        Exception lastFailure = null;
        for (Method method : type.getMethods()) {
            if (!method.getName().equals(name) || !parametersMatch(method, arguments)) {
                continue;
            }
            if (target == null && !Modifier.isStatic(method.getModifiers())) {
                continue;
            }
            try {
                return method.invoke(target, arguments);
            } catch (IllegalArgumentException | IllegalAccessException ex) {
                lastFailure = ex;
            }
        }
        if (lastFailure != null) {
            throw lastFailure;
        }
        throw new NoSuchMethodException(type.getName() + "." + name);
    }

    private static boolean parametersMatch(Method method, Object[] arguments) {
        Class<?>[] parameterTypes = method.getParameterTypes();
        if (parameterTypes.length != arguments.length) {
            return false;
        }
        for (int i = 0; i < parameterTypes.length; i++) {
            Class<?> parameterType = parameterTypes[i];
            Object argument = arguments[i];
            if (argument == null) {
                if (parameterType.isPrimitive()) {
                    return false;
                }
                continue;
            }
            if (parameterType.isPrimitive()) {
                if (!primitiveWrapper(parameterType).isInstance(argument)) {
                    return false;
                }
            } else if (!parameterType.isInstance(argument)) {
                return false;
            }
        }
        return true;
    }

    private static Class<?> primitiveWrapper(Class<?> type) {
        if (type == int.class) {
            return Integer.class;
        }
        if (type == long.class) {
            return Long.class;
        }
        if (type == boolean.class) {
            return Boolean.class;
        }
        if (type == double.class) {
            return Double.class;
        }
        if (type == float.class) {
            return Float.class;
        }
        if (type == short.class) {
            return Short.class;
        }
        if (type == byte.class) {
            return Byte.class;
        }
        if (type == char.class) {
            return Character.class;
        }
        return type;
    }
}
