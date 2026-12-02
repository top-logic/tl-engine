/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.dynamic;

import java.io.IOException;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import jakarta.activation.MimeType;
import jakarta.activation.MimeTypeParseException;

import com.top_logic.ai.mcp.server.authentication.McpCallerContext;
import com.top_logic.ai.mcp.server.UriPattern;
import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.ai.core.agent.RunSecurityBinding;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.security.ReadFilter;

import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;

/**
 * Implementation of {@link DynamicResource} that uses TL-Script expressions to dynamically
 * generate resource content.
 *
 * <p>
 * This class bridges the configuration-based resource template definition
 * ({@link ResourceTemplateConfig}) with the MCP server's resource handling mechanism.
 * It extracts parameters from the URI, passes them to the TL-Script expression,
 * and returns the computed content as an MCP resource.
 * </p>
 *
 * @author Bernhard Haumacher
 */
public class ConfigurableResourceTemplate extends AbstractConfiguredInstance<ResourceTemplateConfig>
		implements DynamicResource {

	private final UriPattern _uriPattern;

	private final QueryExecutor _compiledFunction;

	/**
	 * Creates a {@link ConfigurableResourceTemplate}.
	 *
	 * @param context
	 *        The instantiation context for error reporting.
	 * @param config
	 *        The resource template configuration.
	 */
	public ConfigurableResourceTemplate(InstantiationContext context, ResourceTemplateConfig config) {
		super(context, config);
		_uriPattern = UriPattern.compile(config.getUriTemplate());
		_compiledFunction = compileFunction(config.getContent(), _uriPattern.getParameterNames());
	}

	/**
	 * Compiles the user's TL-Script expression into a function that declares the URI parameters.
	 *
	 * <p>
	 * Wraps the user's expression in nested functions, one for each parameter from the URI
	 * template. Each parameter is declared using
	 * {@link com.top_logic.model.search.expr.config.dom.Expr.Define#create(String, Expr)}.
	 * </p>
	 *
	 * @param bodyExpr
	 *        The user's expression to use as the function body.
	 * @param parameterNames
	 *        The parameter names from the URI template, in order.
	 * @return The compiled function.
	 */
	private static QueryExecutor compileFunction(Expr bodyExpr, List<String> parameterNames) {
		// Wrap the body expression in nested functions, one for each parameter
		// Build from the inside out: for params [a, b], create: a -> (b -> body)
		Expr wrappedExpr = bodyExpr;
		for (int i = parameterNames.size() - 1; i >= 0; i--) {
			String paramName = parameterNames.get(i);
			wrappedExpr = Expr.Define.create(paramName, wrappedExpr);
		}
		return QueryExecutor.compile(wrappedExpr);
	}

	@Override
	public McpServerFeatures.SyncResourceTemplateSpecification createSpecification() {
		McpSchema.ResourceTemplate.Builder builder = McpSchema.ResourceTemplate.builder(getConfig().getUriTemplate(),
			getConfig().getName());

		// Add optional metadata
		if (getConfig().getTitle() != null) {
			builder.title(getConfig().getTitle());
		}

		if (getConfig().getDescription() != null) {
			builder.description(getConfig().getDescription());
		}

		if (getConfig().getMimeType() != null) {
			builder.mimeType(getConfig().getMimeType());
		}

		McpSchema.ResourceTemplate template = builder.build();

		return new McpServerFeatures.SyncResourceTemplateSpecification(
			template,
			this::handleReadRequest
		);
	}

	/**
	 * Handles requests to read this resource.
	 *
	 * <p>
	 * Establishes the calling account's TopLogic context and delegates to
	 * {@link #readResource(McpSchema.ReadResourceRequest, ReadFilter)}.
	 * </p>
	 *
	 * @param exchange
	 *        The MCP server exchange for interacting with the client.
	 * @param request
	 *        The read resource request containing the URI with parameters.
	 * @return The resource content computed by the TL-Script expression.
	 */
	private McpSchema.ReadResourceResult handleReadRequest(
			McpSyncServerExchange exchange,
			McpSchema.ReadResourceRequest request) {

		// Evaluate as the account this request was authenticated as, not in system context: the
		// expression reaches TopLogic services and whatever they can read. Nobody approves anything
		// of an MCP request, as for its tool calls: a run that the expression starts has the limits
		// of a tool call of the request - the tool groups of its credential. The result is filtered
		// with the model access of the same context, so the factory of the application is asked once
		// and decides both.
		return McpCallerContext.inCallerContext(() -> {
			SecurityContext background = ToolContext.forBackgroundRun(McpCallerContext.requireCaller(),
				McpCallerContext.credential()).security();
			try (RunSecurityBinding.Binding run = RunSecurityBinding.bind(background)) {
				return readResource(request, ReadFilter.forSecurity(background.modelSecurity()));
			}
		});
	}

	/**
	 * Reads the resource by executing the TL-Script expression with parameters from the URI.
	 *
	 * <p>
	 * This method must be called within a TopLogic thread context (see {@link #handleReadRequest}).
	 * </p>
	 *
	 * @param request
	 *        The read resource request containing the URI with parameters.
	 * @param readFilter
	 *        What this request may see of the model.
	 * @return The resource content as text.
	 */
	private McpSchema.ReadResourceResult readResource(McpSchema.ReadResourceRequest request,
			ReadFilter readFilter) {
		String uri = request.uri();

		// Extract parameters from URI
		Map<String, String> parameters = _uriPattern.extractParameters(uri);

		// Build argument array in the order of parameter names
		List<String> parameterNames = _uriPattern.getParameterNames();
		Object[] arguments = new Object[parameterNames.size()];
		for (int i = 0; i < parameterNames.size(); i++) {
			String paramName = parameterNames.get(i);
			arguments[i] = parameters.get(paramName);
		}

		// Execute compiled function with parameters as arguments, and remove from its result
		// whatever this request may not read. The expression is administrator-authored, so it
		// may reach anything at all; ReadFilter.visible is structure-preserving, so a filtered
		// result renders exactly like an unfiltered one, minus what has to go.
		//
		// This covers identities, labels and attribute values. It does not cover an aggregate the
		// expression computed itself - all(`X`).size() is a number by the time it arrives here - see
		// ReadFilter and issue #291.
		Object result = readFilter.visible(_compiledFunction.execute(arguments));

		// Handle different result types
		List<McpSchema.ResourceContents> contentsList = createResourceContentsList(uri, result);

		return McpSchema.ReadResourceResult.builder(contentsList).build();
	}

	/**
	 * Creates a list of resource contents from the script result.
	 *
	 * <p>
	 * If the result is a {@link Collection}, each element is converted to a separate
	 * {@link io.modelcontextprotocol.spec.McpSchema.ResourceContents} item. Otherwise, a
	 * single-item list is returned.
	 * </p>
	 *
	 * @param uri
	 *        The resource URI.
	 * @param result
	 *        The result from executing the TL-Script expression.
	 * @return List of resource contents.
	 */
	private List<McpSchema.ResourceContents> createResourceContentsList(String uri, Object result) {
		// Handle Collection - create multiple resource contents
		if (result instanceof Collection<?> collection) {
			List<McpSchema.ResourceContents> contentsList = new ArrayList<>(collection.size());
			for (Object item : collection) {
				contentsList.add(createResourceContents(uri, item));
			}
			return contentsList;
		}

		// Single result - wrap in list
		return List.of(createResourceContents(uri, result));
	}

	/**
	 * Creates resource contents from the script result, handling different return types.
	 *
	 * @param uri
	 *        The resource URI.
	 * @param result
	 *        The result from executing the TL-Script expression.
	 * @return The resource contents with appropriate content type.
	 */
	private McpSchema.ResourceContents createResourceContents(String uri, Object result) {
		// Handle null result
		if (result == null) {
			String mimeType = getConfiguredMimeType("text/plain");
			return McpSchema.TextResourceContents.builder(uri, "").mimeType(mimeType).build();
		}

		// Handle BinaryDataSource - check if text-based or binary
		if (result instanceof BinaryDataSource binaryData) {
			try {
				String contentType = binaryData.getContentType();
				String mimeType = getConfiguredMimeType(contentType);

				// Read binary data into byte array
				byte[] bytes = StreamUtilities.readStreamContents(binaryData);

				// Check if content type is text-based
				if (isTextContentType(contentType)) {
					// Read as text for text-based content types
					String content = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
					return McpSchema.TextResourceContents.builder(uri, content)
						.mimeType(mimeType)
						.build();
				} else {
					// Encode as base64 for blob transport
					String base64Content = java.util.Base64.getEncoder().encodeToString(bytes);
					return McpSchema.BlobResourceContents.builder(uri, base64Content)
						.mimeType(mimeType)
						.build();
				}
			} catch (Exception ex) {
				throw new RuntimeException("Failed to read binary content: " + ex.getMessage(), ex);
			}
		}

		// Handle Map - serialize as JSON
		if (result instanceof Map) {
			String content = serializeMapAsJson((Map<?, ?>) result);
			String mimeType = getConfiguredMimeType("application/json");
			return McpSchema.TextResourceContents.builder(uri, content).mimeType(mimeType).build();
		}

		// Handle HTMLFragment - render to HTML string
		if (result instanceof HTMLFragment htmlFragment) {
			String content = renderHtmlFragment(htmlFragment);
			String mimeType = getConfiguredMimeType("text/html");
			return McpSchema.TextResourceContents.builder(uri, content).mimeType(mimeType).build();
		}

		// Default: convert to string using toString()
		String content = result.toString();
		String mimeType = getConfiguredMimeType("text/plain");
		return McpSchema.TextResourceContents.builder(uri, content).mimeType(mimeType).build();
	}

	/**
	 * Checks if a content type is text-based.
	 *
	 * @param contentType
	 *        The content type string to check.
	 * @return {@code true} if the content type is text-based, {@code false} otherwise.
	 */
	private boolean isTextContentType(String contentType) {
		if (contentType == null) {
			return false;
		}

		try {
			MimeType mimeType = new MimeType(contentType);
			String primaryType = mimeType.getPrimaryType();
			String subType = mimeType.getSubType();

			// Check for text-based content types
			if ("text".equals(primaryType)) {
				return true;
			}

			if ("application".equals(primaryType)) {
				// Check for text-based application types
				if ("json".equals(subType) || "xml".equals(subType) ||
					"javascript".equals(subType) || "x-javascript".equals(subType)) {
					return true;
				}

				// Check for structured text formats (e.g., application/foo+json, application/bar+xml)
				if (subType.endsWith("+json") || subType.endsWith("+xml")) {
					return true;
				}
			}

			return false;
		} catch (MimeTypeParseException ex) {
			// If we can't parse the MIME type, treat it as binary to be safe
			return false;
		}
	}

	/**
	 * Returns the configured MIME type, or the provided default if none is configured.
	 *
	 * @param defaultMimeType
	 *        The default MIME type to use if none is configured.
	 * @return The MIME type to use.
	 */
	private String getConfiguredMimeType(String defaultMimeType) {
		String configured = getConfig().getMimeType();
		return configured != null ? configured : defaultMimeType;
	}

	/**
	 * Serializes a Map as JSON.
	 *
	 * @param map
	 *        The map to serialize.
	 * @return The JSON string representation.
	 */
	private String serializeMapAsJson(Map<?, ?> map) {
		try {
			return JSON.toString(map);
		} catch (Exception ex) {
			throw new RuntimeException("Failed to serialize map as JSON: " + ex.getMessage(), ex);
		}
	}

	/**
	 * Renders an HTMLFragment to an HTML string.
	 *
	 * @param fragment
	 *        The HTML fragment to render.
	 * @return The rendered HTML string.
	 */
	private String renderHtmlFragment(HTMLFragment fragment) {
		StringWriter buffer = new StringWriter();
		try (TagWriter writer = new TagWriter(buffer)) {
			fragment.write(null, writer);
		} catch (IOException ex) {
			throw new RuntimeException("Failed to render HTML fragment: " + ex.getMessage(), ex);
		}
		return buffer.toString();
	}
}
