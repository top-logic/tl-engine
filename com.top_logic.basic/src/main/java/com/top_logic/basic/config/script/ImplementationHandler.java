/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.config.script;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.top_logic.basic.config.ConfiguredInstance;
import com.top_logic.basic.config.PolymorphicConfiguration;

/**
 * {@link InvocationHandler} of a dynamic proxy that implements an interface without a Java class of
 * its own, e.g. by scripts or by a {@link MethodReference}.
 *
 * <p>
 * A call to a method of the implemented interface is dispatched to the {@link MethodImplementation}
 * the handler {@link #lookup(Method) provides} for it. A <code>default</code> method without such
 * an implementation executes its Java body. The methods of {@link Object} are answered by the
 * handler: {@link #isEqual(Object, Object)}, {@link #hashCode(Object)} and {@link #toString()}. A
 * proxy of an implementation that was created from a configuration additionally implements
 * {@link ConfiguredInstance} and answers with that configuration.
 * </p>
 *
 * @see #newProxy()
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public abstract class ImplementationHandler implements InvocationHandler {

	/**
	 * The implementation of a method of the implemented interface.
	 */
	@FunctionalInterface
	public interface MethodImplementation {

		/**
		 * Executes the implementation.
		 *
		 * @param called
		 *        The called method of the implemented interface (or of one of its super
		 *        interfaces).
		 * @param args
		 *        The arguments of the call, <code>null</code> for a call without arguments.
		 * @return The result of the call.
		 * @throws Throwable
		 *         The failure of the implementation, which the caller of the interface method
		 *         receives.
		 */
		Object invoke(Method called, Object[] args) throws Throwable;

	}

	/**
	 * Marker for a method without implementation in {@link #_byMethod}.
	 */
	private static final MethodImplementation NONE = (called, args) -> null;

	private static final String EQUALS = "equals";

	private static final String HASH_CODE = "hashCode";

	private static final String TO_STRING = "toString";

	private final PolymorphicConfiguration<?> _config;

	private final Class<?> _implementedInterface;

	private final Map<Method, MethodImplementation> _byMethod = new ConcurrentHashMap<>();

	/**
	 * Creates a {@link ImplementationHandler}.
	 *
	 * @param config
	 *        The configuration the implementation was created from, <code>null</code> for an
	 *        implementation without configuration.
	 * @param implementedInterface
	 *        The implemented interface.
	 */
	protected ImplementationHandler(PolymorphicConfiguration<?> config, Class<?> implementedInterface) {
		_config = config;
		_implementedInterface = implementedInterface;
	}

	/**
	 * The configuration the implementation was created from, <code>null</code> for an
	 * implementation without configuration.
	 */
	public final PolymorphicConfiguration<?> getConfig() {
		return _config;
	}

	/**
	 * The implemented interface.
	 */
	public final Class<?> getImplementedInterface() {
		return _implementedInterface;
	}

	/**
	 * Creates the proxy that implements {@link #getImplementedInterface()} with this handler.
	 *
	 * @return A proxy of the implemented interface, which is a {@link ConfiguredInstance}, if this
	 *         handler has a {@link #getConfig() configuration}.
	 */
	public final Object newProxy() {
		Class<?>[] interfaces = _config == null ? new Class<?>[] { _implementedInterface }
			: new Class<?>[] { _implementedInterface, ConfiguredInstance.class };
		return Proxy.newProxyInstance(classLoader(_implementedInterface), interfaces, this);
	}

	/**
	 * The class loader that defines the proxy class, it must see the implemented interface and
	 * {@link ConfiguredInstance}.
	 */
	private static ClassLoader classLoader(Class<?> implementedInterface) {
		ClassLoader loader = implementedInterface.getClassLoader();
		if (loader != null) {
			try {
				if (Class.forName(ConfiguredInstance.class.getName(), false, loader) == ConfiguredInstance.class) {
					return loader;
				}
			} catch (ClassNotFoundException ex) {
				// Not visible, use own class loader.
			}
		}
		return ImplementationHandler.class.getClassLoader();
	}

	@Override
	public final Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
		Class<?> declaringClass = method.getDeclaringClass();
		if (declaringClass == Object.class) {
			return invokeObjectMethod(proxy, method, args);
		}
		if (declaringClass == ConfiguredInstance.class && _config != null) {
			return _config;
		}
		MethodImplementation implementation = _byMethod.computeIfAbsent(method, this::lookupNonNull);
		if (implementation != NONE) {
			return implementation.invoke(method, args);
		}
		if (method.isDefault()) {
			return InvocationHandler.invokeDefault(proxy, method, args);
		}
		throw new UnsupportedOperationException("Not implemented: " + method);
	}

	private MethodImplementation lookupNonNull(Method method) {
		MethodImplementation result = lookup(method);
		return result == null ? NONE : result;
	}

	/**
	 * The implementation of the given method.
	 *
	 * <p>
	 * The result is remembered for the given method.
	 * </p>
	 *
	 * @param method
	 *        A method of the implemented interface, or of one of its super interfaces.
	 * @return The implementation, or <code>null</code>, if this handler has no implementation for
	 *         the given method. A <code>default</code> method then executes its Java body.
	 */
	protected abstract MethodImplementation lookup(Method method);

	private Object invokeObjectMethod(Object proxy, Method method, Object[] args) {
		switch (method.getName()) {
			case EQUALS:
				return Boolean.valueOf(isEqual(proxy, args[0]));
			case HASH_CODE:
				return Integer.valueOf(hashCode(proxy));
			case TO_STRING:
				return toString();
			default:
				throw new UnsupportedOperationException("Unexpected method: " + method);
		}
	}

	/**
	 * Implementation of {@link Object#equals(Object)} of the proxy.
	 *
	 * @param proxy
	 *        The proxy of this handler.
	 * @param other
	 *        The object to compare the proxy with, may be <code>null</code>.
	 * @return Whether the given objects are the same. A sub class that compares by value must
	 *         implement {@link #hashCode(Object)} accordingly.
	 */
	protected boolean isEqual(Object proxy, Object other) {
		return proxy == other;
	}

	/**
	 * Implementation of {@link Object#hashCode()} of the proxy.
	 *
	 * @param proxy
	 *        The proxy of this handler.
	 * @return The identity hash code of the proxy.
	 *
	 * @see #isEqual(Object, Object)
	 */
	protected int hashCode(Object proxy) {
		return System.identityHashCode(proxy);
	}

	/**
	 * The handler of the given object, if it is a proxy of an {@link ImplementationHandler}.
	 *
	 * @param object
	 *        Any object, may be <code>null</code>.
	 * @return The handler of the given proxy, <code>null</code>, if the given object is no such
	 *         proxy.
	 */
	public static ImplementationHandler handlerOf(Object object) {
		if (object == null || !Proxy.isProxyClass(object.getClass())) {
			return null;
		}
		return Proxy.getInvocationHandler(object) instanceof ImplementationHandler handler ? handler : null;
	}

	/**
	 * Implementation of {@link Object#toString()} of the proxy.
	 */
	@Override
	public abstract String toString();

}
