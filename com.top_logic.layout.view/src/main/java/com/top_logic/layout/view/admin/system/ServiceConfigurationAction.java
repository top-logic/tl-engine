/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin.system;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.module.ManagedClass.ServiceConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.admin.component.TLServiceUtils;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.ViewMessages;
import com.top_logic.layout.view.command.ViewAction;
import com.top_logic.layout.view.command.WithResultActions;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link ViewAction} storing, discarding or removing the configuration of a service stored in the
 * application, returning the current application services afterwards.
 *
 * <p>
 * The service is the module held by the configured {@link Config#getModule() module channel}. A
 * changed configuration becomes effective with the next start of the service; until then, its module
 * {@link BasicRuntimeModule#isConfigurationChanged() reports a changed configuration}. The returned
 * {@link ServiceSnapshot} is meant to be written to the channel feeding a table of the services,
 * which then shows the changed state.
 * </p>
 *
 * @see TLServiceUtils#storeServiceConfiguration(BasicRuntimeModule, ServiceConfiguration)
 * @see TLServiceUtils#resetServiceConfiguration(BasicRuntimeModule)
 * @see TLServiceUtils#discardConfigurationChanges(BasicRuntimeModule)
 */
public class ServiceConfigurationAction implements ViewAction {

	/**
	 * What a {@link ServiceConfigurationAction} does with the configuration of the service.
	 */
	public enum Mode {
		/**
		 * Store the configuration given as input of the action in the application.
		 *
		 * @see TLServiceUtils#storeServiceConfiguration(BasicRuntimeModule, ServiceConfiguration)
		 */
		SAVE,

		/**
		 * Remove the configuration stored in the application, so that the configuration of the
		 * application's configuration files becomes effective again.
		 *
		 * @see TLServiceUtils#resetServiceConfiguration(BasicRuntimeModule)
		 */
		RESET,

		/**
		 * Discard the changes of the configuration stored in the application made since the last
		 * successful start of the service, so that the stored configuration is the one used by that
		 * start: the one a running service is running with, or a stopped service was last running
		 * with.
		 *
		 * @see TLServiceUtils#discardConfigurationChanges(BasicRuntimeModule)
		 */
		DISCARD;
	}

	/**
	 * Configuration for {@link ServiceConfigurationAction}.
	 *
	 * <p>
	 * App-specific action, referenced by {@code class=} in the services view rather than claiming a
	 * global {@code @TagName}.
	 * </p>
	 */
	public interface Config extends PolymorphicConfiguration<ServiceConfigurationAction>, WithResultActions {

		/** Configuration name for {@link #getMode()}. */
		String MODE = "mode";

		/** Configuration name for {@link #getModule()}. */
		String MODULE = "module";

		@Override
		@ClassDefault(ServiceConfigurationAction.class)
		Class<? extends ServiceConfigurationAction> getImplementationClass();

		/**
		 * What the action does with the configuration of the service.
		 */
		@Name(MODE)
		@Mandatory
		Mode getMode();

		/**
		 * Name of the channel holding the module of the service whose configuration is changed.
		 */
		@Name(MODULE)
		@Mandatory
		String getModule();
	}

	/**
	 * What the user reads about a changed configuration: a running service has to be restarted to
	 * apply it, a stopped one to be started.
	 *
	 * @param running
	 *        The message for a running service.
	 * @param stopped
	 *        The message for a stopped service.
	 */
	private record Notice(ResKey running, ResKey stopped) {

		static final Notice SAVED = new Notice(
			I18NConstants.SERVICE_CONFIGURATION_SAVED,
			I18NConstants.SERVICE_CONFIGURATION_SAVED_STOPPED);

		static final Notice SAVED_UNCHANGED = new Notice(
			I18NConstants.SERVICE_CONFIGURATION_SAVED_UNCHANGED,
			I18NConstants.SERVICE_CONFIGURATION_SAVED_UNCHANGED_STOPPED);

		static final Notice RESET = new Notice(
			I18NConstants.SERVICE_CONFIGURATION_RESET,
			I18NConstants.SERVICE_CONFIGURATION_RESET_STOPPED);

		static final Notice RESET_UNCHANGED = new Notice(
			I18NConstants.SERVICE_CONFIGURATION_RESET_UNCHANGED,
			I18NConstants.SERVICE_CONFIGURATION_RESET_UNCHANGED_STOPPED);

		static final Notice DISCARDED = new Notice(
			I18NConstants.SERVICE_CONFIGURATION_DISCARDED,
			I18NConstants.SERVICE_CONFIGURATION_DISCARDED_STOPPED);

		/** Shows the message fitting the state of the given module. */
		void show(ReactContext context, BasicRuntimeModule<?> module) {
			ViewMessages.info(context, module.isActive() ? running : stopped);
		}
	}

	private final Mode _mode;

	private final String _moduleChannel;

	/**
	 * Creates a new {@link ServiceConfigurationAction} from configuration.
	 */
	@CalledByReflection
	public ServiceConfigurationAction(InstantiationContext context, Config config) {
		_mode = config.getMode();
		_moduleChannel = config.getModule();
	}

	/**
	 * Changes the configuration of the service.
	 *
	 * @param input
	 *        For {@link Mode#SAVE}, the {@link ServiceConfiguration} to store, e.g. the working copy
	 *        a {@code <config-form>} hands to its save actions; ignored for the other modes.
	 * @throws TopLogicException
	 *         When the configuration cannot be stored, e.g. because it violates its constraints.
	 */
	@Override
	public Object execute(ReactContext context, Object input) {
		BasicRuntimeModule<?> module = ServiceLifecycleAction.selectedModule(context, _moduleChannel);
		if (module == null) {
			throw new TopLogicException(I18NConstants.ERROR_NO_SERVICE);
		}
		switch (_mode) {
			case SAVE:
				if (!(input instanceof ServiceConfiguration<?> config)) {
					throw new TopLogicException(I18NConstants.ERROR_NO_SERVICE_CONFIGURATION);
				}
				TLServiceUtils.storeServiceConfiguration(module, config);
				(module.isConfigurationChanged() ? Notice.SAVED : Notice.SAVED_UNCHANGED).show(context, module);
				break;
			case RESET:
				if (TLServiceUtils.resetServiceConfiguration(module)) {
					(module.isConfigurationChanged() ? Notice.RESET : Notice.RESET_UNCHANGED).show(context, module);
				}
				break;
			case DISCARD:
				if (TLServiceUtils.discardConfigurationChanges(module)) {
					Notice.DISCARDED.show(context, module);
				}
				break;
		}
		return ServiceSnapshot.current();
	}

	/**
	 * Tells the user that the configuration has been changed.
	 */
	@Override
	public boolean changesViewState() {
		return true;
	}
}
