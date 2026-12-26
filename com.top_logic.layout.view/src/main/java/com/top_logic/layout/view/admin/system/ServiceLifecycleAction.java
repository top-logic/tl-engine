/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.system;

import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.module.ModuleException;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.ModuleUtil.StartupPhase;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.command.ViewAction;
import com.top_logic.layout.view.command.WithResultActions;

/**
 * {@link ViewAction} returning the current application services for display in a table, and
 * optionally starting, stopping or restarting the selected service first.
 *
 * <p>
 * The returned {@link ServiceSnapshot} is meant to be written to the channel feeding the table of
 * the services. The service to act on is read from the configured
 * {@link Config#getSelection() selection channel} when the action runs. The services it depends on
 * and the services depending on it are included as described at the {@link Mode modes}.
 * </p>
 *
 * @implNote Enumeration uses {@link ModuleUtil#getAllModules()}; lifecycle delegates to
 *           {@link ModuleUtil#startUpWithInterruptedDependents(BasicRuntimeModule)},
 *           {@link ModuleUtil#shutDown(BasicRuntimeModule)}
 *           and {@link ModuleUtil#restart(BasicRuntimeModule)}.
 */
public class ServiceLifecycleAction implements ViewAction {

	/**
	 * What a {@link ServiceLifecycleAction} does before returning the service list.
	 */
	public enum Mode {
		/** Just return the current service snapshot. */
		REFRESH,

		/**
		 * Start the selected service with the services it depends on, and the services depending on
		 * it that a failed restart left stopped.
		 *
		 * @see ModuleUtil#startUpWithInterruptedDependents(BasicRuntimeModule)
		 */
		START,

		/** Stop the selected service (and its dependents). */
		STOP,

		/**
		 * Restart the selected service with the running services depending on it. When this
		 * succeeds, also start the services depending on it that an earlier failed restart left
		 * stopped.
		 *
		 * @see ModuleUtil#restart(BasicRuntimeModule)
		 * @see ModuleUtil#startUpWithInterruptedDependents(BasicRuntimeModule)
		 */
		RESTART;
	}

	/**
	 * Configuration for {@link ServiceLifecycleAction}.
	 *
	 * <p>
	 * App-specific action, referenced by {@code class=} in the services view rather than claiming a
	 * global {@code @TagName}.
	 * </p>
	 */
	public interface Config extends PolymorphicConfiguration<ServiceLifecycleAction>, WithResultActions {

		/** Configuration name for {@link #getMode()}. */
		String MODE = "mode";

		/** Configuration name for {@link #getSelection()}. */
		String SELECTION = "selection";

		@Override
		@ClassDefault(ServiceLifecycleAction.class)
		Class<? extends ServiceLifecycleAction> getImplementationClass();

		/**
		 * What the action does before returning the service list.
		 */
		@Name(MODE)
		@Mandatory
		Mode getMode();

		/**
		 * Name of the channel holding the service to act on; required for all modes but
		 * {@link Mode#REFRESH}.
		 */
		@Name(SELECTION)
		@Nullable
		String getSelection();
	}

	private final Mode _mode;

	private final String _selectionChannel;

	/**
	 * Creates a new {@link ServiceLifecycleAction} from configuration.
	 */
	@CalledByReflection
	public ServiceLifecycleAction(InstantiationContext context, Config config) {
		_mode = config.getMode();
		_selectionChannel = config.getSelection();
	}

	@Override
	public Object execute(ReactContext context, Object input) {
		if (_mode != Mode.REFRESH) {
			BasicRuntimeModule<?> module = selectedModule(context, _selectionChannel);
			if (module != null) {
				apply(context, module);
			}
		}
		return ServiceSnapshot.current();
	}

	/**
	 * Performs the configured lifecycle operation on the given module, reporting any failure to the
	 * user.
	 */
	private void apply(ReactContext context, BasicRuntimeModule<?> module) {
		try {
			switch (_mode) {
				case START:
					ModuleUtil.INSTANCE.startUpWithInterruptedDependents(module);
					break;
				case STOP:
					ModuleUtil.INSTANCE.shutDown(module);
					break;
				case RESTART:
					restart(module);
					break;
				case REFRESH:
					break;
			}
		} catch (ModuleException | RuntimeException ex) {
			String name = ModuleUtil.INSTANCE.getModuleName(module);
			CommandErrors.report(context.getErrorSink(), failureTitle(module), ex,
				"Operation '" + _mode + "' on service '" + name + "'", ServiceLifecycleAction.class);
		}
	}

	/**
	 * The summary of a failed operation: that the operation failed, or, if the service is running
	 * nevertheless, which services depending on it a failed restart left stopped.
	 */
	private static ResKey failureTitle(BasicRuntimeModule<?> module) {
		String label = ServiceSnapshot.label(module);
		if (module.isActive()) {
			List<BasicRuntimeModule<?>> stopped = ModuleUtil.INSTANCE.getInterruptedDependents(module);
			if (!stopped.isEmpty()) {
				return I18NConstants.ERROR_DEPENDENTS_STOPPED__NAME_DEPENDENTS.fill(label,
					String.join(", ", ServiceSnapshot.labels(stopped)));
			}
		}
		return I18NConstants.ERROR_SERVICE_LIFECYCLE__NAME.fill(label);
	}

	/**
	 * Restarts the given module and starts the dependents an earlier failed restart left stopped, in
	 * a single {@link StartupPhase}.
	 */
	private static void restart(BasicRuntimeModule<?> module) throws ModuleException {
		try (StartupPhase phase = ModuleUtil.INSTANCE.beginStartup()) {
			ModuleUtil.INSTANCE.restart(module);
			ModuleUtil.INSTANCE.startUpWithInterruptedDependents(module);
		}
	}

	/**
	 * The module held by the given channel, or {@code null} when nothing is selected.
	 *
	 * @param context
	 *        The context of the action.
	 * @param channelName
	 *        The name of the channel holding the module, {@code null} for none.
	 */
	static BasicRuntimeModule<?> selectedModule(ReactContext context, String channelName) {
		return ViewContext.channelValue(context, channelName) instanceof BasicRuntimeModule<?> module ? module : null;
	}

	/**
	 * Tells the user when the service operation fails.
	 */
	@Override
	public boolean changesViewState() {
		return true;
	}
}
