/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.tool.api.registry;

import java.util.List;

import com.top_logic.ai.tool.api.Tool;
import com.top_logic.basic.config.script.NoScriptImplementation;

/**
 * Factory for creating {@link Tool} instances.
 *
 * <p>
 * A tool factory is responsible for producing a list of tools that can be used by AI agents. Each
 * factory can create multiple tools, and the tools are identified by their names within the
 * factory's namespace.
 * </p>
 *
 * <p>
 * A factory is implemented in Java only: a script cannot create the {@link Tool} objects that
 * {@link #createTools()} hands over. Tools written in TL-Script are entries of a factory for script
 * tools instead.
 * </p>
 */
@NoScriptImplementation
public interface ToolFactory extends AutoCloseable {

	/**
	 * Creates the list of tools provided by this factory.
	 *
	 * <p>
	 * This method is typically called once during service initialization. The returned tools will
	 * be registered in the {@link ToolRegistryService} and made available to AI agents.
	 * </p>
	 *
	 * @return A list of tools created by this factory. Must not be null.
	 */
	List<Tool> createTools();

	/**
	 * Releases what this factory and its tools hold, e.g. network clients with threads of their
	 * own.
	 *
	 * <p>
	 * Called by the {@link ToolRegistryService} when it shuts down. The tools of this factory are
	 * not called afterwards.
	 * </p>
	 */
	@Override
	default void close() {
		// Nothing to release.
	}

}
