/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.basic.contextmenu.config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.module.ManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.UICategory;
import com.top_logic.layout.form.values.edit.InAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.AcceptableClassifiers;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.provider.LabelProviderService.RegisterableConfig;
import com.top_logic.layout.provider.LabelProviderService.Registry;
import com.top_logic.tool.boundsec.CommandHandler;
import com.top_logic.tool.boundsec.CommandHandlerFactory;

/**
 * Service providing the context menu commands for objects of certain types.
 */
@ServiceDependencies({
	CommandHandlerFactory.Module.class,

	// The types are resolved and searched in the same way.
	LabelProviderService.Module.class,
})
@Label("Context menus")
@ServiceCategory.Of(UICategory.class)
public class ContextMenuService extends ManagedClass implements ContextMenuCommandsProvider {

	/**
	 * Configuration of the {@link ContextMenuService}.
	 */
	public interface Config extends ServiceConfiguration<ContextMenuService> {

		/**
		 * Configuration of type-specific context menu entries.
		 */
		@Name("context-menus")
		@Key(value = ContextMenuConfig.TYPE)
		List<ContextMenuConfig> getContextMenus();

	}

	/**
	 * Type-specific context menu commands configuration.
	 */
	public interface ContextMenuConfig extends RegisterableConfig {

		/**
		 * @see #getCommands()
		 */
		String COMMANDS = "commands";

		/**
		 * Type-specific commands to add to context menus for the given {@link #getType()}.
		 */
		@Name(COMMANDS)
		@DefaultContainer
		@Options(fun = InAppImplementations.class)
		@AcceptableClassifiers("context-menu")
		List<CommandHandler.ConfigBase<? extends CommandHandler>> getCommands();

	}

	private final ContextCommandRegistry _contextCommands;

	/**
	 * Creates a {@link ContextMenuService} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public ContextMenuService(InstantiationContext context, Config config) {
		super(context, config);

		_contextCommands = new ContextCommandRegistry(context, config.getContextMenus());
	}

	@Override
	public boolean hasContextMenuCommands(Object obj) {
		return _contextCommands.hasContextMenuCommands(obj);
	}

	/**
	 * Context menu commands configured for certain types.
	 * 
	 * @see Config#getContextMenus()
	 */
	@Override
	public List<CommandHandler> getContextCommands(Object obj) {
		return _contextCommands.getContextCommands(obj);
	}

	/**
	 * The {@link ContextMenuCommandsProvider} for the globally configured commands.
	 * 
	 * @return The {@link ContextMenuService}, or a provider without commands, if the service is not
	 *         started.
	 */
	public static ContextMenuCommandsProvider getCommandsProvider() {
		return Module.INSTANCE.isActive() ? Module.INSTANCE.getImplementationInstance() : NoContextMenuCommands.INSTANCE;
	}

	/**
	 * Type-specific registry for {@link CommandHandler}s.
	 */
	static class ContextCommandRegistry extends Registry<List<CommandHandler>>
			implements ContextMenuCommandsProvider {

		/**
		 * Creates a {@link ContextCommandRegistry}.
		 */
		public ContextCommandRegistry(InstantiationContext context, List<ContextMenuConfig> list) {
			super(Collections.emptyList());

			CommandHandlerFactory factory = CommandHandlerFactory.getInstance();
			for (ContextMenuConfig config : list) {
				List<CommandHandler> handlers = new ArrayList<>(list.size());
				for (CommandHandler.ConfigBase<? extends CommandHandler> handlerConfig : config.getCommands()) {
					CommandHandler handler = factory.getCommand(context, handlerConfig);
					handlers.add(handler);
				}
				register(context, config, Collections.unmodifiableList(handlers));
			}
		}

		@Override
		public boolean hasContextMenuCommands(Object obj) {
			return !lookup(obj).isEmpty();
		}

		@Override
		public List<CommandHandler> getContextCommands(Object obj) {
			return lookup(obj);
		}
	}

	/**
	 * Singleton reference to {@link ContextMenuService}.
	 */
	public static final class Module extends TypedRuntimeModule<ContextMenuService> {

		/**
		 * Singleton {@link ContextMenuService.Module} instance.
		 */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton constructor.
		}

		@Override
		public Class<ContextMenuService> getImplementation() {
			return ContextMenuService.class;
		}

	}

}
