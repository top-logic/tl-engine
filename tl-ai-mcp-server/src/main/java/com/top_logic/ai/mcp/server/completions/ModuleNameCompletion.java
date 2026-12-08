/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.completions;

import java.util.List;
import java.util.stream.Collectors;

import com.top_logic.ai.mcp.server.authentication.McpCaller;
import com.top_logic.ai.mcp.server.publication.McpCompletionDefinition;
import com.top_logic.ai.mcp.server.publication.McpCompletionDefinition.Completion;
import com.top_logic.ai.mcp.server.resources.ModuleTypesResource;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLModule;
import com.top_logic.util.model.ModelService;

/**
 * MCP completion handler that provides module name suggestions for resource template parameters.
 *
 * <p>
 * This completion handler provides suggestions for the {@code moduleName} parameter in resource
 * templates like {@code toplogic://model/modules/{moduleName}/types}. It returns a list of all
 * available module names in the TopLogic model, optionally filtered by a prefix.
 * </p>
 *
 * <p>
 * The completion handler supports partial matching - if the user has typed part of a module name,
 * only modules starting with that prefix are returned.
 * </p>
 *
 * @author Bernhard Haumacher
 */
public class ModuleNameCompletion {

	/** Parameter name for module name in resource templates. */
	public static final String PARAMETER_NAME = "moduleName";

	/**
	 * The MCP completion definition for the module name parameter.
	 *
	 * <p>
	 * This creates a completion that responds to requests for the {@link #PARAMETER_NAME module
	 * name} parameter in the {@link ModuleTypesResource#URI_TEMPLATE resource URI template}.
	 * </p>
	 *
	 * @return The completion definition to publish.
	 */
	public static McpCompletionDefinition definition() {
		return new McpCompletionDefinition(ModuleTypesResource.URI_TEMPLATE, ModuleNameCompletion::complete);
	}

	/**
	 * Handles completion requests for module names.
	 *
	 * <p>
	 * Establishes the calling account's TopLogic context and delegates to {@link #getModuleCompletions(String)}.
	 * </p>
	 *
	 * @param caller
	 *        The account the request was authenticated as.
	 * @param argumentName
	 *        The name of the parameter being completed.
	 * @param value
	 *        The partial module name typed so far.
	 * @return The completion result with matching module names.
	 */
	private static Completion complete(McpCaller caller, String argumentName, String value) {
		return McpCaller.require(caller).inContext(() -> Completion.of(getModuleCompletions(value)));
	}

	/**
	 * Gets module name completions, optionally filtered by a prefix.
	 *
	 * @param prefix
	 *        The partial module name to filter by (may be empty for all modules).
	 * @return List of module names matching the prefix.
	 */
	private static List<String> getModuleCompletions(String prefix) {
		TLModel model = ModelService.getApplicationModel();

		return model.getModules().stream()
			.map(TLModule::getName)
			.filter(name -> prefix == null || prefix.isEmpty() || name.startsWith(prefix))
			.sorted()
			.collect(Collectors.toList());
	}
}
