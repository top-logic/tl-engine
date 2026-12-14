/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import com.top_logic.ai.tool.api.AICategory;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.TypedRuntimeModule;

import reactor.core.scheduler.Schedulers;

/**
 * Owner of the threads of Project Reactor, which the MCP library runs on.
 *
 * <p>
 * Reactor starts the threads of its shared schedulers with their first use and keeps them for the
 * lifetime of its classes. These threads are created by the application, so they hold its class
 * loader. This service ends them when the application stops: its shutdown shuts the shared
 * schedulers down. A service using the MCP library depends on this service, so it has closed its
 * connections before the threads end.
 * </p>
 *
 * <p>
 * A use of Reactor after the shutdown creates the shared schedulers anew, e.g. after a restart of
 * this service.
 * </p>
 *
 * @see Schedulers#shutdownNow()
 */
@ServiceCategory.Of(AICategory.class)
public class ReactorRuntime extends ConfiguredManagedClass<ReactorRuntime.Config<?>> {

	/**
	 * Configuration of {@link ReactorRuntime}.
	 */
	public interface Config<I extends ReactorRuntime> extends ConfiguredManagedClass.Config<I> {
		// No properties.
	}

	/**
	 * Creates a {@link ReactorRuntime} from configuration.
	 */
	public ReactorRuntime(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	protected void shutDown() {
		try {
			Schedulers.shutdownNow();
		} finally {
			super.shutDown();
		}
	}

	/**
	 * Module for {@link ReactorRuntime}.
	 */
	public static final class Module extends TypedRuntimeModule<ReactorRuntime> {

		/** Singleton. */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton.
		}

		@Override
		public Class<ReactorRuntime> getImplementation() {
			return ReactorRuntime.class;
		}
	}

}
