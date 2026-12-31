/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.tools;

import java.util.List;
import java.util.Map;

import com.top_logic.ai.mcp.server.authentication.McpCaller;
import com.top_logic.ai.mcp.server.publication.McpToolDefinition;
import com.top_logic.ai.mcp.server.publication.McpToolResult;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.basic.Logger;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.ai.core.security.CredentialScope;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.ToolPermissionFilter;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.TurnCommitMessage;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.core.tools.ToolExecutions;

/**
 * Adapter that converts the {@link McpExposure published} tools of the application to MCP
 * {@link McpToolDefinition tool definitions}.
 *
 * <p>
 * This adapter bridges the tl-ai-core tool system (used by in-app AI agents) with the MCP
 * protocol, allowing external AI clients to use the same tools via HTTP.
 * </p>
 *
 * <p>
 * A call executes as the account the request was authenticated as, and is authorized exactly like a
 * call from the chat UI: the account's roles decide which tools it reaches, and its model access
 * rights decide what those tools may see and change. What differs is that an MCP caller has
 * <b>nobody to answer an approval prompt</b>, so the run is a background run and the credential of
 * the request is its additional ceiling: the tool groups of a personal access token or an OAuth
 * grant, the roles of the account for an API key - see
 * {@link ToolContext#forBackgroundRun(Person, CredentialScope)}.
 * </p>
 *
 * <p>
 * {@code tools/list} shows a caller only the published tools it may call: the
 * {@link McpToolDefinition#visibility() visibility} of a definition asks the same gate a call
 * passes, for the account the listing request authenticated as.
 * </p>
 */
public class McpToolAdapter {

	/**
	 * The MCP definition of a published tool.
	 *
	 * <p>
	 * The definition carries {@link McpToolAnnotations annotations} derived from the tool's
	 * {@link Tool#mode() mode} and {@link Tool#group() group}, so that a client that does not know
	 * this application can still tell a read from a write before it calls one. The same display
	 * name is given in both places, because the top-level field is the newer one and an older client
	 * reads only the one in the annotations, see {@link McpToolAnnotations#of(Tool, String)}.
	 * </p>
	 *
	 * @param published
	 *        The tool and how it is published.
	 * @return The tool definition that wraps the tool.
	 */
	public static McpToolDefinition define(McpExposure.Published published) {
		Tool tool = published.tool();
		String name = published.name();
		return new McpToolDefinition(name, published.title(), published.description(),
			tool.schema().inputSchemaJson(), McpToolAnnotations.of(tool, published.title()),
			(caller, arguments) -> handleToolCall(caller, name, arguments, tool),
			caller -> isVisible(caller, name, tool));
	}

	/**
	 * Whether {@code tools/list} shows the given published tool to the given caller.
	 *
	 * <p>
	 * Decided by the {@link #callGate(ToolContext) gate of a call}, in its quiet form: a listing
	 * enumerates every published tool and must not write a log line for a tool nobody called. A tool
	 * whose {@link Tool#confirmEveryCall() every call a person confirms} is hidden, too: an MCP
	 * client has no way to ask that person. A request without an account, and a check that fails, hide the tool: an error escaping this
	 * method would fail the whole listing.
	 * </p>
	 *
	 * @param caller
	 *        The caller of the listing request, <code>null</code> if there is none.
	 * @param publishedName
	 *        The name the tool is published under, for the log.
	 * @param tool
	 *        The tool behind it.
	 */
	static boolean isVisible(McpCaller caller, String publishedName, Tool tool) {
		if (caller == null) {
			// Defence in depth, as for a call: McpAuthenticationFilter refuses an unauthenticated
			// request long before this.
			Logger.error("Hid MCP tool '" + publishedName + "' from a tools/list request without an"
				+ " authenticated account.", McpToolAdapter.class);
			return false;
		}
		Person account = caller.account();
		try {
			ToolContext context = ToolContext.forBackgroundRun(account, caller.credential());
			return ToolPermissionFilter.unconfirmableReason(tool, context) == null && callGate(context).test(tool);
		} catch (RuntimeException ex) {
			Logger.error("Hid MCP tool '" + publishedName + "' from the tools/list of account '"
				+ account.getName() + "': checking its access failed: " + ex.getMessage(), ex,
				McpToolAdapter.class);
			return false;
		}
	}

	/**
	 * The gate a published tool passes for the run of the given context, before it is called and to
	 * be listed.
	 */
	private static ToolPermissionFilter callGate(ToolContext context) {
		return new ToolPermissionFilter(context.security());
	}

	/**
	 * Handles an MCP tool call by delegating to the tool, as the account the request authenticated as.
	 */
	private static McpToolResult handleToolCall(McpCaller caller, String name, Map<String, Object> arguments,
			Tool tool) {
		try {
			McpCaller.require(caller);
		} catch (IllegalStateException ex) {
			// Defence in depth: the filter refuses an unauthenticated request long before this. A
			// call that reaches here without an account has escaped the filter, which is a
			// deployment fault and not something to run anyway.
			Logger.error("Refused MCP tool call '" + name + "': " + ex.getMessage(), ex,
				McpToolAdapter.class);
			return McpToolResult.error(ex.getMessage());
		}
		Person account = caller.account();

		ToolContext context = ToolContext.forBackgroundRun(account, caller.credential());

		String denial = callGate(context).denialReason(tool);
		if (denial == null) {
			denial = ToolPermissionFilter.unconfirmableReason(tool, context);
		}
		if (denial != null) {
			Logger.info("Denied MCP tool call '" + name + "' for account '"
				+ account.getName() + "': " + denial, McpToolAdapter.class);
			return McpToolResult.error(denial);
		}

		return execute(name, arguments, tool, context);
	}

	/**
	 * Runs the tool and persists what it changed, or rolls the change back.
	 *
	 * <p>
	 * The single-call counterpart of one {@code AgentLoop} turn: a transaction only for a tool that
	 * writes state this application's transaction covers, committed after the tool ran, and an
	 * all-or-nothing rollback on any failure. The tool checks its writes under the caller's rights
	 * itself, as it does in a chat turn. A {@code READ} tool needs none of it, and an
	 * {@code EXTERNAL} one has nothing this transaction could take back. The change is committed with
	 * the {@link Tool#commitMessage(Map, com.top_logic.ai.tool.api.ToolExecutionContext) message}
	 * of the call, see {@link TurnCommitMessage}.
	 * </p>
	 */
	private static McpToolResult execute(String name, Map<String, Object> arguments, Tool tool,
			ToolContext context) {
		TransactionScope scope = context.transaction();
		// The mode of this call, not of the tool: the dry run of a write tool changes nothing.
		boolean writes = ToolCatalog.callMode(tool, arguments).writesApplicationState();
		ResKey commitMessage = null;
		if (writes) {
			scope.begin();
		}
		// What ToolExecutions binds for a tool call of an agent loop, also around the commit message,
		// whose expression is a script, too: a run that a script of this call starts has the limits of
		// this request, which is a background run.
		try (ToolExecutions.RunBinding run = ToolExecutions.bindRun(context)) {
			if (writes) {
				// Before the call, in its transaction: what it is about to delete can still be read.
				commitMessage = TurnCommitMessage.of(context.runInfo().agentName(), null,
					List.of(ToolCatalog.commitMessage(tool, arguments, context)));
			}
			ToolResult result = tool.execute(arguments, context);

			if (writes) {
				scope.commit(commitMessage);
			}

			return published(result);
		} catch (Exception ex) {
			Logger.error("Error executing MCP tool call '" + name + "': " + ex.getMessage(),
				ex, McpToolAdapter.class);
			return McpToolResult.error("Error executing tool '" + name + "': " + ex.getMessage());
		} finally {
			// Rolls back a transaction that is still open - a tool that threw, or a commit that
			// failed - and releases the locks the tool acquired. A no-op after a successful commit,
			// which clears the transaction itself.
			scope.close();
		}
	}

	/**
	 * What an external MCP client is told a tool answered.
	 *
	 * <p>
	 * A tool that reports a failure instead of throwing is published with {@code isError: true}, the
	 * one bit the protocol carries beside the text. Without this a returned failure left this server
	 * as a <em>successful</em> call whose text happened to say otherwise, and a client had nothing but
	 * the English to go on (Gitea #387) - while the three framework refusals below it were flagged
	 * correctly all along.
	 * </p>
	 */
	static McpToolResult published(ToolResult result) {
		if (result.failed()) {
			return McpToolResult.error(result.text());
		}
		return McpToolResult.of(result.text());
	}
}
