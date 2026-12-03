/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import com.top_logic.ai.mcp.server.authentication.McpCaller;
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
import com.top_logic.basic.Logger;

import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.server.McpFeature;
import io.modelcontextprotocol.modern.server.McpRequestContext;
import io.modelcontextprotocol.modern.server.McpServer;
import io.modelcontextprotocol.modern.server.McpSyncResponse;
import io.modelcontextprotocol.modern.server.feature.McpSyncCompletionHandler;
import io.modelcontextprotocol.modern.server.feature.McpSyncResource;
import io.modelcontextprotocol.modern.server.feature.McpSyncResourceRepository;
import io.modelcontextprotocol.modern.server.feature.McpSyncResourceTemplate;
import io.modelcontextprotocol.modern.server.feature.McpSyncTool;
import io.modelcontextprotocol.modern.server.feature.McpSyncToolRepository;
import io.modelcontextprotocol.modern.server.feature.ResourceTemplatesPage;
import io.modelcontextprotocol.modern.server.feature.ResourcesFeature;
import io.modelcontextprotocol.modern.server.feature.ResourcesPage;
import io.modelcontextprotocol.modern.server.feature.ToolsFeature;
import io.modelcontextprotocol.modern.server.feature.ToolsPage;
import io.modelcontextprotocol.modern.server.transport.HttpServletMcpTransport;

/**
 * Registers an {@link McpPublication} with an MCP server of the stateless SDK API
 * ({@link McpServer#builder()}), which serves the protocol revision
 * {@value McpSchema#LATEST_PROTOCOL_VERSION}.
 *
 * <p>
 * That revision has no session: a client starts with {@code server/discover} instead of
 * {@code initialize}, and every request stands alone. The counterpart for the session-based
 * revisions is {@link McpSessionServerAdapter}; both are built from the same publication, so a client
 * sees the same tools, resource templates and completions in every revision.
 * </p>
 *
 * <h2>The caller</h2>
 *
 * <p>
 * {@link HttpServletMcpTransport} hands a handler the {@link McpTransportContext} its context
 * extractor built from the servlet request. {@link #transportContext(HttpServletRequest)} is that
 * extractor: it runs on the request thread inside the authentication filter and puts the
 * {@link McpCaller} that the filter bound to {@link McpCallerContext} under {@link #CALLER}. Each
 * handler takes its caller from there ({@link #caller(McpRequestContext)}), never from the thread.
 * </p>
 *
 * <p>
 * The transport resolves every request but {@code subscriptions/listen}, which this server does not
 * serve, through {@code handleBlocking}, and the SDK runs the synchronous handlers of a blocking
 * request on the calling thread. So a handler runs on the servlet request thread, in the
 * {@code TLContext} the authentication filter opened for the caller, exactly as on the session-based
 * path.
 * </p>
 */
public class McpStatelessServerAdapter {

	/**
	 * Key of the {@link McpCaller} in the {@link McpTransportContext} of a request.
	 */
	public static final String CALLER = McpCaller.class.getName();

	private McpStatelessServerAdapter() {
		// Static utility.
	}

	/**
	 * Registers everything the given publication holds with the given server.
	 *
	 * @see #features(McpPublication)
	 */
	public static McpServer.Builder install(McpPublication publication, McpServer.Builder builder) {
		String instructions = publication.getInstructions();
		if (instructions != null) {
			builder.instructions(instructions);
		}
		return builder.features(features(publication));
	}

	/**
	 * The features that serve the given publication.
	 *
	 * <p>
	 * Every feature contributes the methods it serves and the capabilities it announces in
	 * {@code server/discover}; a feature added here is served and announced without further
	 * registration. The {@link McpPublication#getSkills() skills} are served by the
	 * {@link McpSkillsFeature}, their files as resources.
	 * </p>
	 */
	public static List<McpFeature> features(McpPublication publication) {
		List<McpFeature> features = new ArrayList<>();
		features.add(ToolsFeature.ofSync(new ToolRepository(publication.getTools())));
		features.add(ResourcesFeature.ofSync(new ResourceRepository(publication.getResourceTemplates(),
			publication.getCompletions(), publication.getSkills())));
		if (publication.hasSkills()) {
			features.add(new McpSkillsFeature(publication.getSkills()));
		}
		return features;
	}

	/**
	 * The {@link McpTransportContext} of a request: the {@link McpCaller} the authentication filter
	 * bound to the request thread, under {@link #CALLER}.
	 *
	 * <p>
	 * The context extractor of the {@link HttpServletMcpTransport}. It is invoked on the request
	 * thread before the request is dispatched.
	 * </p>
	 *
	 * @param request
	 *        The servlet request; its account is the one bound to the calling thread.
	 * @return The context, {@link McpTransportContext#EMPTY} if no caller is bound.
	 */
	public static McpTransportContext transportContext(HttpServletRequest request) {
		McpCaller caller = McpCallerContext.current();
		if (caller == null) {
			return McpTransportContext.EMPTY;
		}
		return McpTransportContext.create(Map.of(CALLER, caller));
	}

	/**
	 * The caller of the given request, as {@link #transportContext(HttpServletRequest)} recorded it.
	 *
	 * @return The caller, or <code>null</code> if the request was not authenticated - which every
	 *         definition refuses, see {@link McpCaller#require(McpCaller)}.
	 */
	public static McpCaller caller(McpRequestContext context) {
		return context.transportContext().get(CALLER) instanceof McpCaller caller ? caller : null;
	}

	/**
	 * The {@code tools/list} and {@code tools/call} of the published tools.
	 *
	 * <p>
	 * A tool that is not published is unknown. Of the published ones, {@code tools/list} shows a
	 * caller only those whose {@link McpToolDefinition#visibility() visibility} admits it; a call is
	 * authorized by the {@link McpToolDefinition#handler() handler} of the tool.
	 * </p>
	 */
	private static final class ToolRepository implements McpSyncToolRepository {

		private final List<McpToolDefinition> _definitions;

		private final Map<String, McpSyncTool> _tools = new LinkedHashMap<>();

		ToolRepository(List<McpToolDefinition> definitions) {
			_definitions = List.copyOf(definitions);
			for (McpToolDefinition definition : _definitions) {
				_tools.put(definition.name(), tool(definition));
			}
		}

		@Override
		public ToolsPage list(McpRequestContext context, String cursor) {
			McpCaller caller = caller(context);
			List<McpSchema.Tool> visible = new ArrayList<>();
			for (McpToolDefinition definition : _definitions) {
				if (definition.visibility().isVisibleTo(caller)) {
					visible.add(_tools.get(definition.name()).definition());
				}
			}
			return ToolsPage.of(visible);
		}

		@Override
		public McpSyncTool find(McpRequestContext context, String name) {
			return _tools.get(name);
		}
	}

	/**
	 * The tool of the given definition.
	 */
	public static McpSyncTool tool(McpToolDefinition definition) {
		McpSchema.Tool.Builder tool = McpSchema.Tool
			.builder(definition.name(), McpJsonDefaults.getMapper(), definition.inputSchema())
			.title(definition.title())
			.description(definition.description());
		if (definition.hints() != null) {
			tool.annotations(toolAnnotations(definition.hints()));
		}

		McpToolDefinition.Handler handler = definition.handler();
		return McpSyncTool.of(tool.build(), (context, request) -> {
			Map<String, Object> arguments = request.arguments();
			return McpSyncResponse.result(
				toolResult(handler.call(caller(context), arguments == null ? Map.of() : arguments)));
		});
	}

	/**
	 * The {@code annotations} of a tool definition.
	 */
	public static McpSchema.ToolAnnotations toolAnnotations(McpToolHints hints) {
		return new McpSchema.ToolAnnotations(hints.title(), hints.readOnlyHint(), hints.destructiveHint(),
			hints.idempotentHint(), hints.openWorldHint());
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
			.addContent(McpSchema.TextContent.builder(result.text()).build());
		if (result.isError()) {
			builder.isError(true);
		}
		return builder.build();
	}

	/**
	 * The {@code resources/templates/list}, {@code resources/read} and {@code completion/complete} of
	 * the published resource templates.
	 *
	 * <p>
	 * The fixed resources are the files of the skills offered to the caller, so {@code resources/list}
	 * lists them, and a skill file is read as the skill is now. Any other URI is read by the first
	 * template it matches, see {@link UriPattern#matchesResource(String)}; a completion is served for
	 * the template with its {@link McpCompletionDefinition#uriTemplate() URI template}.
	 * </p>
	 */
	private static final class ResourceRepository implements McpSyncResourceRepository {

		private final List<McpSchema.ResourceTemplate> _templates = new ArrayList<>();

		private final Map<String, McpSyncResourceTemplate> _templateByUri = new LinkedHashMap<>();

		private final Map<UriPattern, McpSyncResource> _resources = new LinkedHashMap<>();

		private final McpSkillSource _skills;

		ResourceRepository(List<McpResourceTemplateDefinition> templates,
				List<McpCompletionDefinition> completions, McpSkillSource skills) {
			_skills = skills;
			for (McpResourceTemplateDefinition definition : templates) {
				McpSchema.ResourceTemplate template = resourceTemplate(definition);
				_templates.add(template);
				_templateByUri.put(definition.uriTemplate(), McpSyncResourceTemplate.of(template));
				_resources.put(UriPattern.compile(definition.uriTemplate()), resource(definition.reader()));
			}
			for (McpCompletionDefinition completion : completions) {
				McpSyncResourceTemplate template = _templateByUri.get(completion.uriTemplate());
				if (template == null) {
					Logger.warn("MCP completion for '" + completion.uriTemplate() + "' is not served: no resource"
						+ " template with this URI template is published.", McpStatelessServerAdapter.class);
					continue;
				}
				_templateByUri.put(completion.uriTemplate(), template.withCompletionHandler(completion(completion)));
			}
		}

		@Override
		public ResourcesPage list(McpRequestContext context, String cursor) {
			if (_skills == null) {
				return ResourcesPage.of(List.of());
			}
			List<McpSchema.Resource> resources = new ArrayList<>();
			for (McpSkill skill : _skills.skills(caller(context))) {
				resources.add(skillResource(skill));
			}
			return ResourcesPage.of(resources);
		}

		@Override
		public ResourceTemplatesPage listTemplates(McpRequestContext context, String cursor) {
			return ResourceTemplatesPage.of(_templates);
		}

		@Override
		public McpSyncResource find(McpRequestContext context, String uri) {
			String skillName = McpSkill.nameOf(uri);
			if (_skills != null && skillName != null) {
				McpSkill skill = _skills.skill(caller(context), skillName);
				if (skill == null) {
					return null;
				}
				return McpSyncResource.of((readContext, request) -> McpSyncResponse.result(
					readResult(List.of(skill.contents()))));
			}
			for (Map.Entry<UriPattern, McpSyncResource> entry : _resources.entrySet()) {
				if (entry.getKey().matchesResource(uri)) {
					return entry.getValue();
				}
			}
			return null;
		}

		@Override
		public McpSyncResourceTemplate findTemplate(McpRequestContext context, String uriTemplate) {
			return _templateByUri.get(uriTemplate);
		}

		@Override
		public boolean supportsCompletion() {
			return _templateByUri.values().stream().anyMatch(template -> template.completionHandler() != null);
		}
	}

	/**
	 * The description of the given resource template.
	 */
	public static McpSchema.ResourceTemplate resourceTemplate(McpResourceTemplateDefinition definition) {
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
		return template.build();
	}

	/**
	 * The description of the file of the given skill in {@code resources/list}.
	 */
	public static McpSchema.Resource skillResource(McpSkill skill) {
		return McpSchema.Resource.builder(skill.uri(), skill.name())
			.description(skill.description())
			.mimeType(McpSkill.MIME_TYPE)
			.size(Long.valueOf(skill.size()))
			.build();
	}

	private static McpSyncResource resource(McpResourceTemplateDefinition.Reader reader) {
		return McpSyncResource.of((context, request) -> McpSyncResponse.result(
			readResult(reader.read(caller(context), request.uri()))));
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
	 * The completion handler of the given completion.
	 */
	public static McpSyncCompletionHandler completion(McpCompletionDefinition definition) {
		McpCompletionDefinition.Completer completer = definition.completer();
		return (context, request) -> {
			McpSchema.CompleteRequest.CompleteArgument argument = request.argument();
			String name = argument != null ? argument.name() : null;
			String value = argument != null && argument.value() != null ? argument.value() : "";
			McpCompletionDefinition.Completion completion = completer.complete(caller(context), name, value);
			return McpSchema.CompleteResult.of(new McpSchema.CompleteResult.Completion(
				completion.values(), completion.total(), Boolean.valueOf(completion.hasMore())));
		};
	}

}
