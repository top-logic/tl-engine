/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.script;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;

import com.top_logic.ai.tool.api.AnswerMarking;
import com.top_logic.ai.tool.api.P;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMethod;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.operations.ArgumentDescriptor;
import com.top_logic.model.search.expr.config.operations.ScriptFunction;
import com.top_logic.ai.core.scripting.HtmlToMarkdown;
import com.top_logic.ai.core.tools.script.messages.FunctionDocResult;
import com.top_logic.ai.core.tools.script.messages.FunctionListResult;
import com.top_logic.ai.core.tools.util.DataClassSerializer;

/**
 * Tool for listing TLScript functions and retrieving documentation.
 * <p>
 * This tool provides access to the TLScript function registry, allowing AI agents to discover
 * available functions and retrieve detailed documentation for them. It uses {@link SearchBuilder}
 * to access the function metadata.
 * </p>
 */
public class TLScriptReferenceTool {

	/**
	 * Configuration for {@link TLScriptReferenceTool}.
	 */
	public interface Config extends PolymorphicConfiguration<TLScriptReferenceTool> {
		// no additional properties
	}

	/** Stands for any number of additional arguments. */
	private static final String VAR_ARGS = "...";

	/**
	 * Creates a new {@link TLScriptReferenceTool}.
	 */
	public TLScriptReferenceTool() {
		// stateless tool
	}

	/**
	 * Creates a new {@link TLScriptReferenceTool} from configuration.
	 */
	@SuppressWarnings("unused")
	@CalledByReflection
	public TLScriptReferenceTool(InstantiationContext context, Config config) {
		// no-op for stateless tools
	}

	/**
	 * Lists all available TLScript functions and methods.
	 * <p>
	 * Returns a list of function names that can be used in TLScript expressions. These functions
	 * are the building blocks for writing TLScript code.
	 * </p>
	 *
	 * @return JSON object containing the list of function names.
	 */
	@ToolMethod(description = "List all available TLScript functions and methods. Returns function names that can be used in TLScript expressions.", mode = ToolMode.READ, group = ToolGroups.SCRIPT, marking = AnswerMarking.NONE)
	public String listTLScriptFunctions() {
		Map<String, Object> args = new HashMap<>();

		return doListTLScriptFunctions(args);
	}

	private String doListTLScriptFunctions(Map<String, Object> args) {
		try {
			SearchBuilder<?> searchBuilder = SearchBuilder.getInstance();
			List<String> functionNames = searchBuilder.getMethodNames();

			// Build response using msgbuf data class
			FunctionListResult result = FunctionListResult.create();
			result.setFunctions(functionNames);

			return DataClassSerializer.toJson(result, TLScriptReferenceTool.class, "listTLScriptFunctions()", args);

		} catch (Exception ex) {
			String error = "Failed to list TLScript functions: " + ex.getMessage();
			Logger.error(error, ex, TLScriptReferenceTool.class);
			return DataClassSerializer.errorToJson(error, TLScriptReferenceTool.class, "listTLScriptFunctions()", args);
		}
	}

	/**
	 * Gets detailed documentation for a specific TLScript function.
	 * <p>
	 * Returns the function signature, description, parameters, return value, and usage examples
	 * when available. This helps understand how to use the function correctly in TLScript code.
	 * </p>
	 *
	 * @param functionName
	 *        Name of the TLScript function to get documentation for.
	 * @return JSON object containing the function documentation if available, or an error message
	 *         if not found.
	 */
	@ToolMethod(description = "Get detailed documentation for a specific TLScript function. Returns signature, description, and usage information.", mode = ToolMode.READ, group = ToolGroups.SCRIPT, marking = AnswerMarking.NONE)
	public String getTLScriptFunctionDocumentation(
			@P("Name of the TLScript function") String functionName) {

		Map<String, Object> args = new HashMap<>();
		args.put("functionName", functionName);

		return doGetTLScriptFunctionDocumentation(functionName, args);
	}

	private String doGetTLScriptFunctionDocumentation(String functionName, Map<String, Object> args) {
		try {
			// Validate parameters
			if (functionName == null || functionName.trim().isEmpty()) {
				String error = "Function name is required";
				Logger.error("getTLScriptFunctionDocumentation() error: " + error,
					TLScriptReferenceTool.class);
				return DataClassSerializer.errorToJson(error, TLScriptReferenceTool.class, "getTLScriptFunctionDocumentation()", args);
			}

			SearchBuilder<?> searchBuilder = SearchBuilder.getInstance();

			Optional<String> documentation =
				searchBuilder.getDocumentation(DummyDisplayContext.newInstance(), functionName);

			ScriptFunction function = searchBuilder.getFunction(functionName);
			List<String> parameters = function == null ? List.of() : parameters(function.descriptor());

			// Build response using msgbuf data class
			FunctionDocResult result = FunctionDocResult.create()
				.setParameters(parameters);

			if (documentation.isPresent()) {
				// Convert HTML documentation to Markdown
				String htmlDoc = documentation.get();
				String markdownDoc = HtmlToMarkdown.convert(htmlDoc);
				result.setDocumentation(markdownDoc);
			} else {
				result.setErrorMessage("No documentation available for function: " + functionName);
			}

			return DataClassSerializer.toJson(result, TLScriptReferenceTool.class, "getTLScriptFunctionDocumentation()", args);

		} catch (Exception ex) {
			String error = "Failed to get function documentation: " + ex.getMessage();
			Logger.error(error, ex, TLScriptReferenceTool.class);
			return DataClassSerializer.errorToJson(error, TLScriptReferenceTool.class, "getTLScriptFunctionDocumentation()", args);
		}
	}

	/**
	 * The names of the parameters, a function accepting any number of arguments ends with
	 * {@link #VAR_ARGS}.
	 */
	private static List<String> parameters(ArgumentDescriptor descriptor) {
		int maxArgs = descriptor.getMaxArgCnt();
		if (maxArgs < 0) {
			List<String> result = new ArrayList<>(descriptor.getArgumentNames());
			result.add(VAR_ARGS);
			return result;
		}
		return IntStream.range(0, maxArgs).mapToObj(descriptor::getArgumentName).toList();
	}

}
