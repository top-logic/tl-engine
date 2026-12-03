/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolExecutionContext;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.ai.tool.api.ToolSchema;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.util.TLContext;

/**
 * The tool that stands for an MCP server in the context of the person, as long as the person has
 * no sign-in there and the server lists no tools without one, or the server gave no answer when the
 * agent was built.
 *
 * <p>
 * Named <code>mcp__&lt;server&gt;</code> and described by the
 * {@link SignIn.Config#getDescription() description} of the sign-in, so that the model knows what
 * the server offers. A call asks the person to sign in (see {@link McpSignInPrompt}), then hands the
 * tools the server offers the person to the run, which can call them in the same run.
 * </p>
 *
 * <p>
 * It stands for the tools of its server, so the tool access policy offers it to a person exactly when
 * it lets the person use a tool of the server: through the group of the server, or through an entry
 * that names a tool of the server (see
 * {@link com.top_logic.ai.core.security.RoleToolAccess#explain(java.util.Collection, com.top_logic.ai.core.security.ToolIdentity)}).
 * A person who may use none is not asked for a sign-in that gives them nothing.
 * </p>
 */
public final class McpSignInTool implements Tool {

	private static final String INPUT_SCHEMA = "{\"type\":\"object\",\"properties\":{}}";

	private final String _serverName;

	private final McpServerRegistry _registry;

	private final McpSignInPrompt _prompt;

	private final Consumer<List<Tool>> _addTools;

	/**
	 * Creates a {@link McpSignInTool}.
	 *
	 * @param serverName
	 *        The name of the server in the context of the person.
	 * @param registry
	 *        The registry of the server.
	 * @param addTools
	 *        Hands the tools of the server for the person to the running agent.
	 */
	public McpSignInTool(String serverName, McpServerRegistry registry, Consumer<List<Tool>> addTools) {
		this(serverName, registry, McpSignInPrompt.DEFAULT, addTools);
	}

	/**
	 * Creates a {@link McpSignInTool} that asks with the given prompt.
	 */
	McpSignInTool(String serverName, McpServerRegistry registry, McpSignInPrompt prompt,
			Consumer<List<Tool>> addTools) {
		_serverName = serverName;
		_registry = registry;
		_prompt = prompt;
		_addTools = addTools;
	}

	/**
	 * The name of the MCP server this tool stands for, as configured in {@link McpServerRegistry}.
	 */
	public String getServerName() {
		return _serverName;
	}

	@Override
	public String name() {
		return nameOf(_serverName);
	}

	/**
	 * The name of the tool that stands for the given server.
	 *
	 * @param serverName
	 *        The name of the server, as configured in {@link McpServerRegistry}.
	 */
	public static String nameOf(String serverName) {
		return "mcp__" + McpTool.sanitize(serverName);
	}

	/**
	 * Whether the given tool name, as an administrator writes it in the tool access policy, names a
	 * tool of the given server.
	 *
	 * <p>
	 * Read from the name, because before the sign-in the server lists no tools. Two servers whose
	 * names start alike can therefore both claim a name: <code>mcp__a__b__c</code> is the tool
	 * <code>b__c</code> of server <code>a</code> and the tool <code>c</code> of server
	 * <code>a__b</code>.
	 * </p>
	 *
	 * @param toolName
	 *        The tool name of the policy entry.
	 * @param serverName
	 *        The name of the server.
	 */
	public static boolean namesToolOf(String toolName, String serverName) {
		return toolName.startsWith(nameOf(serverName) + "__");
	}

	@Override
	public String description() {
		SignIn<?> signIn = _registry.getSignIn(_serverName);
		String offers = signIn == null ? _serverName : signIn.getConfig().getDescription().strip();
		return offers + (offers.endsWith(".") ? "" : ".") + " Its tools need the sign-in of the user. Call this tool to ask the user to sign in; "
			+ "afterwards the tools of this service are available in this run.";
	}

	@Override
	public ToolSchema schema() {
		return new ToolSchema(name(), description(), INPUT_SCHEMA);
	}

	/**
	 * Only asks the person; the tools of the server are called afterwards, each with its own gate.
	 */
	@Override
	public ToolMode mode() {
		return ToolMode.READ;
	}

	/**
	 * Never: the call may wait for the person, and two cards for one server would ask twice.
	 */
	@Override
	public boolean isConcurrencySafe() {
		return false;
	}

	@Override
	public ToolResult execute(Map<String, Object> args, ToolExecutionContext context) {
		Person person = TLContext.currentUser();
		try {
			if (!_registry.isSignedIn(person, _serverName)) {
				McpTool.signIn(_registry, _prompt, person, _serverName, context);
			}
		} catch (McpTool.McpSignInFailed ex) {
			return ToolResult.failure(ex.getMessage());
		} catch (McpSignInService.KeyUnavailableException ex) {
			return ToolResult.failure(McpTool.keyUnavailable(_registry, _serverName, ex));
		}
		List<Tool> tools = _registry.getTools(person, _serverName);
		String label = McpSignInPrompt.quoted(_registry.getLabel(_serverName));
		if (tools == null) {
			return ToolResult.failure("Error: " + label + " gives no answer right now. Answer without this service.");
		}
		if (tools.isEmpty()) {
			return ToolResult.failure("Error: the user is signed in at " + label
				+ ", but the service offers no tools to the user. Answer without this service.");
		}
		_addTools.accept(tools);
		return ToolResult.of("The user is signed in at " + label + ". These tools are available now: "
			+ tools.stream().map(Tool::name).collect(Collectors.joining(", ")) + ".");
	}

}
