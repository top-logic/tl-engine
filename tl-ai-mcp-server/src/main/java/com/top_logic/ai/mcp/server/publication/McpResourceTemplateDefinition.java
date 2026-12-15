/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.publication;

import java.util.List;
import java.util.Objects;

import com.top_logic.ai.mcp.server.authentication.McpCaller;

/**
 * A family of resources the MCP endpoint publishes under a URI template, independent of the
 * protocol revision that serves it.
 *
 * @param uriTemplate
 *        The URI template (RFC 6570) of the resources, e.g. {@code toplogic://instance/{tid}}.
 * @param name
 *        The programmatic name of the template.
 * @param title
 *        The name a person reads for it, <code>null</code> for none.
 * @param description
 *        What the resources hold, <code>null</code> for none.
 * @param mimeType
 *        The MIME type of the resources, <code>null</code> if it differs between them.
 * @param reader
 *        Reads a resource of the template.
 *
 * @see McpPublication#addResourceTemplate(McpResourceTemplateDefinition)
 */
public record McpResourceTemplateDefinition(String uriTemplate, String name, String title,
		String description, String mimeType, Reader reader) {

	/**
	 * Creates a {@link McpResourceTemplateDefinition}.
	 */
	public McpResourceTemplateDefinition {
		Objects.requireNonNull(uriTemplate, "uriTemplate");
		Objects.requireNonNull(name, "name");
		Objects.requireNonNull(reader, "reader");
	}

	/**
	 * Reads a resource of a {@link McpResourceTemplateDefinition}.
	 */
	@FunctionalInterface
	public interface Reader {

		/**
		 * The contents of the resource with the given URI.
		 *
		 * @param caller
		 *        The account the request was authenticated as; <code>null</code> if the protocol
		 *        adapter found none, which the reader refuses, see {@link McpCaller#require(McpCaller)}.
		 * @param uri
		 *        The URI of the resource, matching the {@link McpResourceTemplateDefinition#uriTemplate()
		 *        template}.
		 * @return The contents of the resource. A resource that cannot be read may answer a content
		 *         describing the problem, or throw.
		 */
		List<McpResourceContents> read(McpCaller caller, String uri);
	}

}
