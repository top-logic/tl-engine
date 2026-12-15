/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.ai.mcp.server.authentication.McpCallerContext;
import com.top_logic.ai.mcp.server.publication.McpCompletionDefinition;
import com.top_logic.ai.mcp.server.publication.McpPublication;
import com.top_logic.ai.mcp.server.publication.McpResourceContents;
import com.top_logic.ai.mcp.server.publication.McpResourceTemplateDefinition;
import com.top_logic.ai.mcp.server.publication.McpSkill;
import com.top_logic.ai.mcp.server.publication.McpSkillSource;
import com.top_logic.ai.mcp.server.publication.McpToolDefinition;
import com.top_logic.ai.mcp.server.publication.McpToolHints;
import com.top_logic.ai.mcp.server.publication.McpToolResult;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncListFilter;
import io.modelcontextprotocol.spec.McpError;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.ServerCapabilities;

/**
 * Registers an {@link McpPublication} with an MCP server of the session-based SDK API
 * ({@link McpServer#sync}).
 *
 * <p>
 * The handlers of that server run on the servlet request thread (it is built with
 * {@code immediateExecution(true)}), so the caller each definition is handed is the one
 * {@link McpCallerContext} holds for the request.
 * </p>
 */
public class McpSessionServerAdapter {

	private McpSessionServerAdapter() {
		// Static utility.
	}

	/**
	 * Registers everything the given publication holds with the given server.
	 *
	 * <p>
	 * A tool that is not registered here is an unknown tool to every MCP client. Of the registered
	 * ones, {@code tools/list} shows a caller only those it may call, see
	 * {@link #toolFilter(List)}.
	 * </p>
	 *
	 * <p>
	 * This server API lists only resources registered when the server is built. The files of the
	 * {@link McpSkillSource#announced() announced} skills are registered as such; reading one
	 * resolves the skill anew, see {@link #skillFile(McpSkillSource, McpSkill)}.
	 * </p>
	 */
	public static void install(McpPublication publication, McpServer.SyncSpecification<?> builder) {
		builder.capabilities(ServerCapabilities.builder().resources(true, true).tools(true).build());
		String instructions = publication.getInstructions();
		if (instructions != null) {
			builder.instructions(instructions);
		}

		if (publication.hasSkills()) {
			McpSkillSource skills = publication.getSkills();
			for (McpSkill skill : skills.announced()) {
				builder.resources(skillFile(skills, skill));
			}
		}

		for (McpResourceTemplateDefinition template : publication.getResourceTemplates()) {
			builder.resourceTemplates(resourceTemplate(template));
		}
		for (McpCompletionDefinition completion : publication.getCompletions()) {
			builder.completions(completion(completion));
		}
		List<McpToolDefinition> tools = publication.getTools();
		for (McpToolDefinition tool : tools) {
			builder.tools(tool(tool));
		}
		builder.addToolFilter(toolFilter(tools));
	}

	/**
	 * The specification of the given resource template.
	 */
	public static McpServerFeatures.SyncResourceTemplateSpecification resourceTemplate(
			McpResourceTemplateDefinition definition) {
		McpSchema.ResourceTemplate.Builder template =
			McpSchema.ResourceTemplate.builder(definition.uriTemplate(), definition.name());
		if (definition.title() != null) {
			template.title(definition.title());
		}
		if (definition.description() != null) {
			template.description(definition.description());
		}
		if (definition.mimeType() != null) {
			template.mimeType(definition.mimeType());
		}

		McpResourceTemplateDefinition.Reader reader = definition.reader();
		return new McpServerFeatures.SyncResourceTemplateSpecification(template.build(),
			(exchange, request) -> readResult(reader.read(McpCallerContext.current(), request.uri())));
	}

	/**
	 * The specification of the file of the given skill.
	 *
	 * <p>
	 * Listed as the skill was announced, without a size, which a change of the skill would make
	 * wrong; read as the skill is offered to the caller of the read. A skill that is no longer
	 * offered is answered as an unknown resource.
	 * </p>
	 */
	public static McpServerFeatures.SyncResourceSpecification skillFile(McpSkillSource skills, McpSkill announced) {
		McpSchema.Resource resource = McpSchema.Resource.builder(announced.uri(), announced.name())
			.description(announced.description())
			.mimeType(McpSkill.MIME_TYPE)
			.build();
		String name = announced.name();
		return new McpServerFeatures.SyncResourceSpecification(resource, (exchange, request) -> {
			McpSkill skill = skills.skill(McpCallerContext.current(), name);
			if (skill == null) {
				throw McpError.RESOURCE_NOT_FOUND.apply(request.uri());
			}
			return readResult(List.of(skill.contents()));
		});
	}

	private static McpSchema.ReadResourceResult readResult(List<McpResourceContents> contents) {
		List<McpSchema.ResourceContents> result = new ArrayList<>(contents.size());
		for (McpResourceContents content : contents) {
			result.add(resourceContents(content));
		}
		return McpSchema.ReadResourceResult.builder(result).build();
	}

	private static McpSchema.ResourceContents resourceContents(McpResourceContents content) {
		return switch (content) {
			case McpResourceContents.Text text ->
				McpSchema.TextResourceContents.builder(text.uri(), text.text()).mimeType(text.mimeType()).build();
			case McpResourceContents.Blob blob ->
				McpSchema.BlobResourceContents.builder(blob.uri(), blob.blob()).mimeType(blob.mimeType()).build();
		};
	}

	/**
	 * The specification of the given completion.
	 */
	public static McpServerFeatures.SyncCompletionSpecification completion(McpCompletionDefinition definition) {
		McpCompletionDefinition.Completer completer = definition.completer();
		return new McpServerFeatures.SyncCompletionSpecification(
			new McpSchema.ResourceReference(definition.uriTemplate()),
			(exchange, request) -> {
				McpSchema.CompleteRequest.CompleteArgument argument = request.argument();
				String name = argument != null ? argument.name() : null;
				String value = argument != null && argument.value() != null ? argument.value() : "";
				McpCompletionDefinition.Completion completion =
					completer.complete(McpCallerContext.current(), name, value);
				return new McpSchema.CompleteResult(new McpSchema.CompleteResult.CompleteCompletion(
					completion.values(), completion.total(), Boolean.valueOf(completion.hasMore())));
			});
	}

	/**
	 * The specification of the given tool.
	 */
	public static McpServerFeatures.SyncToolSpecification tool(McpToolDefinition definition) {
		McpSchema.Tool.Builder tool = McpSchema.Tool
			.builder(definition.name(), McpJsonDefaults.getMapper(), definition.inputSchema())
			.title(definition.title())
			.description(definition.description());
		if (definition.hints() != null) {
			tool.annotations(toolAnnotations(definition.hints()));
		}

		McpToolDefinition.Handler handler = definition.handler();
		return McpServerFeatures.SyncToolSpecification.builder()
			.tool(tool.build())
			.callHandler((exchange, request) -> {
				Map<String, Object> arguments = request.arguments();
				return toolResult(handler.call(McpCallerContext.current(), arguments == null ? Map.of() : arguments));
			})
			.build();
	}

	/**
	 * The {@code annotations} of a tool definition.
	 */
	public static McpSchema.ToolAnnotations toolAnnotations(McpToolHints hints) {
		return new McpSchema.ToolAnnotations(hints.title(), hints.readOnlyHint(), hints.destructiveHint(),
			hints.idempotentHint(), hints.openWorldHint(), null);
	}

	/**
	 * The result of a tool call.
	 *
	 * <p>
	 * A successful call leaves {@code isError} out rather than sending {@code false}.
	 * </p>
	 */
	public static McpSchema.CallToolResult toolResult(McpToolResult result) {
		McpSchema.CallToolResult.Builder builder = McpSchema.CallToolResult.builder()
			.content(List.of(McpSchema.TextContent.builder(result.text()).build()));
		if (result.isError()) {
			builder.isError(Boolean.TRUE);
		}
		return builder.build();
	}

	/**
	 * The filter that decides which of the given tools {@code tools/list} shows to the caller of a
	 * listing request.
	 *
	 * <p>
	 * A tool is listed if and only if its {@link McpToolDefinition#visibility() visibility} admits
	 * the caller. A tool the filter does not know, because it was not published through an
	 * {@link McpPublication}, is left to whoever registered it and stays listed.
	 * </p>
	 *
	 * <p>
	 * The filter runs on the servlet request thread of the listing request, so the account
	 * {@code McpAuthenticationFilter} bound for that request is the one it decides for.
	 * </p>
	 */
	public static McpSyncListFilter<McpSchema.Tool> toolFilter(List<McpToolDefinition> tools) {
		Map<String, McpToolDefinition> toolByName = new HashMap<>();
		for (McpToolDefinition tool : tools) {
			toolByName.put(tool.name(), tool);
		}
		return (transportContext, mcpTool) -> {
			McpToolDefinition tool = toolByName.get(mcpTool.name());
			return tool == null || tool.visibility().isVisibleTo(McpCallerContext.current());
		};
	}

}
