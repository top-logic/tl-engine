/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.util;

import java.lang.ref.Cleaner;
import java.lang.ref.Cleaner.Cleanable;
import java.lang.ref.Reference;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.RuntimeCategory;

/**
 * Service owning the {@link Cleaner} of the engine that runs clean up actions for objects that
 * became unreachable.
 *
 * <p>
 * Replacement for {@link Object}'s finalization: Instead of overriding the finalize method, an
 * object registers an action that is run when the object is no longer reachable.
 * </p>
 *
 * <p>
 * Note: The registered action must not reference the registered object, neither directly nor
 * indirectly (e.g. as lambda or inner class capturing <code>this</code>). Otherwise, the object
 * never becomes unreachable and the action is never run.
 * </p>
 *
 * <p>
 * The {@link Cleaner} and its thread live while this service runs. When the service shuts down, it
 * removes every registration that is still open from the {@link Cleaner}; the {@link OnShutdown}
 * behavior of a registration decides whether its action is dropped or run at that moment.
 * Afterwards, the service holds neither the {@link Cleaner} nor a registration nor an action, so
 * that the {@link Cleaner}'s thread ends. A service that registers actions declares this service in
 * its {@link ServiceDependencies}, so that it stops before this service.
 * </p>
 *
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
@Label("Resource cleaner")
@ServiceCategory.Of(RuntimeCategory.class)
public class ResourceCleaner extends ConfiguredManagedClass<ResourceCleaner.Config<?>> {

	/**
	 * What happens to the action of a registration that is still open when the
	 * {@link ResourceCleaner} shuts down.
	 */
	public enum OnShutdown {

		/**
		 * The action is dropped without being run.
		 *
		 * <p>
		 * For actions that only matter while the application runs, e.g. clearing in-memory caches,
		 * or reporting an object that was not closed before it became unreachable.
		 * </p>
		 */
		DISCARD,

		/**
		 * The action is run once.
		 *
		 * <p>
		 * For actions that release a resource outside of the application, e.g. deleting a
		 * temporary file.
		 * </p>
		 */
		RUN;

	}

	/**
	 * Configuration of {@link ResourceCleaner}.
	 */
	public interface Config<I extends ResourceCleaner> extends ConfiguredManagedClass.Config<I> {
		// No properties.
	}

	/**
	 * Guards {@link #_cleaner}, and adding to {@link #_open} against {@link #shutDown()}.
	 */
	private final Object _lock = new Object();

	/**
	 * The {@link Cleaner}, <code>null</code> while this service is not running.
	 */
	private Cleaner _cleaner;

	/**
	 * The registrations whose action has neither run nor been dropped.
	 */
	private final Set<Registration> _open = ConcurrentHashMap.newKeySet();

	/**
	 * Creates a {@link ResourceCleaner} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public ResourceCleaner(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	/**
	 * Registers an action that is run when the given object becomes unreachable.
	 *
	 * <p>
	 * When the {@link ResourceCleaner} shuts down before the object becomes unreachable, the action
	 * is {@link OnShutdown#DISCARD dropped}.
	 * </p>
	 *
	 * @param obj
	 *        The object to watch.
	 * @param action
	 *        The action to run, when the given object becomes unreachable. Must not reference the
	 *        given object.
	 * @return The {@link Cleanable} to run the action explicitly (e.g. when the resource is closed
	 *         regularly). The action is run at most once.
	 * @throws IllegalStateException
	 *         If the {@link ResourceCleaner} is not running.
	 *
	 * @see #register(Object, OnShutdown, Runnable)
	 */
	public static Cleanable register(Object obj, Runnable action) {
		return register(obj, OnShutdown.DISCARD, action);
	}

	/**
	 * Registers an action that is run when the given object becomes unreachable.
	 *
	 * @param obj
	 *        The object to watch.
	 * @param onShutdown
	 *        What happens to the action, when the {@link ResourceCleaner} shuts down before the
	 *        object becomes unreachable.
	 * @param action
	 *        The action to run, when the given object becomes unreachable. Must not reference the
	 *        given object.
	 * @return The {@link Cleanable} to run the action explicitly (e.g. when the resource is closed
	 *         regularly). The action is run at most once.
	 * @throws IllegalStateException
	 *         If the {@link ResourceCleaner} is not running.
	 */
	public static Cleanable register(Object obj, OnShutdown onShutdown, Runnable action) {
		Module module = Module.INSTANCE;
		if (!module.isActive()) {
			throw notRunning();
		}
		ResourceCleaner service;
		try {
			service = module.getImplementationInstance();
		} catch (IllegalStateException ex) {
			// Stopped in the meantime.
			throw notRunning();
		}
		return service.registerAction(obj, onShutdown, action);
	}

	private static IllegalStateException notRunning() {
		return new IllegalStateException("The " + ResourceCleaner.class.getName()
			+ " is not running. The service registering a clean up action must declare "
			+ ResourceCleaner.Module.class.getName() + " in its " + ServiceDependencies.class.getSimpleName()
			+ ", a test must start it in its setup.");
	}

	/**
	 * Registers an action with this service.
	 *
	 * @see #register(Object, OnShutdown, Runnable)
	 */
	public Cleanable registerAction(Object obj, OnShutdown onShutdown, Runnable action) {
		Registration registration = new Registration(_open, onShutdown, action);
		synchronized (_lock) {
			if (_cleaner == null) {
				throw notRunning();
			}
			_open.add(registration);
			registration.setCleanable(_cleaner.register(obj, registration));
		}
		// The object must not become unreachable before its registration is complete.
		Reference.reachabilityFence(obj);
		return registration.getCleanable();
	}

	/**
	 * The number of registrations whose action has neither run nor been dropped.
	 */
	public int getOpenRegistrations() {
		return _open.size();
	}

	@Override
	protected void startUp() {
		super.startUp();
		synchronized (_lock) {
			_cleaner = Cleaner.create();
		}
	}

	@Override
	protected void shutDown() {
		try {
			List<Registration> open;
			synchronized (_lock) {
				_cleaner = null;
				open = new ArrayList<>(_open);
				_open.clear();
			}
			for (Registration registration : open) {
				try {
					registration.close();
				} catch (Throwable ex) {
					Logger.error("Clean up action failed during shutdown.", ex, ResourceCleaner.class);
				}
			}
		} finally {
			super.shutDown();
		}
	}

	/**
	 * Action registered with the {@link Cleaner} that runs the action of the registrant at most
	 * once and removes itself from the open registrations.
	 */
	private static final class Registration implements Runnable {

		private final Set<Registration> _open;

		private final OnShutdown _onShutdown;

		private final AtomicReference<Runnable> _action;

		private Cleanable _cleanable;

		Registration(Set<Registration> open, OnShutdown onShutdown, Runnable action) {
			_open = open;
			_onShutdown = onShutdown;
			_action = new AtomicReference<>(action);
		}

		void setCleanable(Cleanable cleanable) {
			_cleanable = cleanable;
		}

		Cleanable getCleanable() {
			return _cleanable;
		}

		@Override
		public void run() {
			_open.remove(this);
			Runnable action = _action.getAndSet(null);
			if (action != null) {
				action.run();
			}
		}

		/**
		 * Removes this registration from the {@link Cleaner} and runs or drops its action
		 * according to its {@link OnShutdown} behavior.
		 */
		void close() {
			if (_onShutdown == OnShutdown.DISCARD) {
				_action.set(null);
			}
			_cleanable.clean();
		}

	}

	/**
	 * Singleton reference to {@link ResourceCleaner}.
	 */
	public static final class Module extends TypedRuntimeModule<ResourceCleaner> {

		/**
		 * Singleton {@link Module} instance.
		 */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton constructor.
		}

		@Override
		public Class<ResourceCleaner> getImplementation() {
			return ResourceCleaner.class;
		}

	}

}
