/*
 * SPDX-FileCopyrightText: 2001 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.monitor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.DebugHelper;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedPolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.module.ManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.OperationsCategory;

/**
 * Collects the health-check results of all registered {@link MonitorComponent}s.
 *
 * <p>
 * A {@link MonitorComponent} checks a certain function of the application. This
 * {@link ManagedClass} collects the results from all {@link MonitorComponent}s.
 * </p>
 *
 * @see MonitorComponent#checkState(MonitorResult)
 * @see #checkApplication()
 *
 * @author <a href="mailto:mga@top-logic.com">Michael G&auml;nsler</a>
 */
@Label("Application monitor")
@ServiceCategory.Of(OperationsCategory.class)
public class ApplicationMonitor extends ManagedClass {

	/**
	 * Configuration of the {@link ApplicationMonitor}.
	 * 
	 * @since 5.7.5
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public interface Config extends ManagedClass.ServiceConfiguration<ApplicationMonitor> {

		/**
		 * Registered {@link MonitorComponent}s.
		 */
		@Key(NamedPolymorphicConfiguration.NAME_ATTRIBUTE)
		Map<String, NamedPolymorphicConfiguration<? extends MonitorComponent>> getComponents();

	}

	/**
	 * The known {@link MonitorComponent monitors} by their key, in the order of the configuration
	 * followed by the order of their registration.
	 *
	 * <p>
	 * Every access is synchronized on the map itself.
	 * </p>
	 */
	private final Map<String, MonitorComponent> _monitors;

	/**
	 * Creates a new {@link ApplicationMonitor} from the given configuration.
	 * 
	 * @param context
	 *        {@link InstantiationContext} to instantiate sub configurations.
	 * @param config
	 *        Configuration for this {@link ApplicationMonitor}.
	 * 
	 * @throws ConfigurationException
	 *         iff configuration is invalid.
	 */
	public ApplicationMonitor(InstantiationContext context, Config config) throws ConfigurationException {
		super(context, config);
		_monitors = TypedConfiguration.getInstanceMap(context, config.getComponents());
	}

	/**
	 * Return a string representation of this instance.
	 * 
	 * @return The string representation for debugging.
	 */
	@Override
	public String toString() {
		int size;
		synchronized (_monitors) {
			size = _monitors.size();
		}
		return getClass().getName() + " [monitors: " + size + "]";
	}

	/**
	 * Append the given monitor to the list of known monitors in the application.
	 * 
	 * <p>
	 * A monitor may be registered while a {@link #checkApplication() check} is running.
	 * </p>
	 * 
	 * @param aKey
	 *        The key to find the component later on.
	 * @param aComponent
	 *        The component to be added.
	 * @return <code>true</code>, if adding changed the list of monitors.
	 */
	public boolean registerMonitor(String aKey, MonitorComponent aComponent) {
		synchronized (_monitors) {
			return _monitors.put(aKey, aComponent) == null;
		}
	}

	/**
	 * Remove the given monitor from the list of known monitors in the application.
	 * 
	 * <p>
	 * A monitor may be removed while a {@link #checkApplication() check} is running. That check may
	 * still ask the removed monitor for its state.
	 * </p>
	 * 
	 * @param aKey
	 *        The key of the component to be removed.
	 * @return <code>true</code>, if removing changed the list of monitors.
	 */
	public boolean unregisterMonitor(String aKey) {
		synchronized (_monitors) {
			return _monitors.remove(aKey) != null;
		}
	}

	/**
	 * Check the state of the application.
	 * 
	 * <p>
	 * This method asks each monitor that is registered at the time of the call for the current
	 * state of its monitored component, in the order of the configuration followed by the order of
	 * registration. The {@link MonitorMessage messages} reported by the monitors are appended to
	 * the result. A monitor that fails with an exception is logged and does not stop the check of
	 * the other monitors.
	 * </p>
	 * 
	 * <p>
	 * Each call creates a result of its own. The monitors are asked without holding a lock, so that
	 * monitors can be {@link #registerMonitor(String, MonitorComponent) registered} and
	 * {@link #unregisterMonitor(String) removed} during a check.
	 * </p>
	 * 
	 * @return The result of the checks of all known monitors.
	 */
	public MonitorResult checkApplication() {
		List<MonitorComponent> monitors;
		synchronized (_monitors) {
			monitors = new ArrayList<>(_monitors.values());
		}
		MonitorResult result = new MonitorResult();

		for (MonitorComponent monitorComponent : monitors) {
			try {
				long start = System.currentTimeMillis();
				monitorComponent.checkState(result);
				long delta = System.currentTimeMillis() - start;
				if (delta > 1000) {
					StringBuilder longRunningCheck = new StringBuilder();
					longRunningCheck.append("Check of  ");
					longRunningCheck.append(monitorComponent.getDescription());
					longRunningCheck.append(" needed ");
					longRunningCheck.append(DebugHelper.getTime(delta));
					Logger.warn(longRunningCheck.toString(), ApplicationMonitor.class);
				}
			} catch (Throwable aThrow) {
				Logger.warn("Unable to check state in " + monitorComponent, aThrow, this);
			}
		}

		return result;
	}

	/**
	 * Return the component for the given key.
	 * 
	 * @param aKey
	 *        The key of the component as defined in the configuration file.
	 * @return The requested component, may be <code>null</code>.
	 */
	public MonitorComponent getMonitor(String aKey) {
		synchronized (_monitors) {
			return _monitors.get(aKey);
		}
	}

    /**
     * Return the only instance of this class.
     * 
     * @return    The requested singleton.
     */
	public static ApplicationMonitor getInstance() {
		return Module.INSTANCE.getImplementationInstance();
    }

	/**
	 * Module for {@link ApplicationMonitor}.
	 * 
	 * @since 5.7.5
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public static final class Module extends TypedRuntimeModule<ApplicationMonitor> {

		/** Singleton {@link ApplicationMonitor.Module} instance. */
		public static final Module INSTANCE = new Module();

		private Module() {
			// singleton instance
		}

		@Override
		public Class<ApplicationMonitor> getImplementation() {
			return ApplicationMonitor.class;
		}

	}
}
