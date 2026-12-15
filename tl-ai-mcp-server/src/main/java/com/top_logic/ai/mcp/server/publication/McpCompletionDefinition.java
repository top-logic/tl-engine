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
 * Suggestions for the variables of a published resource template, independent of the protocol
 * revision that serves them.
 *
 * @param uriTemplate
 *        The {@link McpResourceTemplateDefinition#uriTemplate() URI template} whose variables are
 *        completed.
 * @param completer
 *        Computes the suggestions.
 *
 * @see McpPublication#addCompletion(McpCompletionDefinition)
 */
public record McpCompletionDefinition(String uriTemplate, Completer completer) {

	/**
	 * Creates a {@link McpCompletionDefinition}.
	 */
	public McpCompletionDefinition {
		Objects.requireNonNull(uriTemplate, "uriTemplate");
		Objects.requireNonNull(completer, "completer");
	}

	/**
	 * Computes suggestions for a variable of a {@link McpCompletionDefinition#uriTemplate() URI
	 * template}.
	 */
	@FunctionalInterface
	public interface Completer {

		/**
		 * The values to suggest.
		 *
		 * @param caller
		 *        The account the request was authenticated as; <code>null</code> if the protocol
		 *        adapter found none, which the completer refuses, see
		 *        {@link McpCaller#require(McpCaller)}.
		 * @param argumentName
		 *        The name of the variable being completed, <code>null</code> if the request names
		 *        none.
		 * @param value
		 *        What has been entered so far, never <code>null</code>.
		 */
		Completion complete(McpCaller caller, String argumentName, String value);
	}

	/**
	 * The answer of a {@link Completer}.
	 *
	 * @param values
	 *        The suggested values.
	 * @param total
	 *        The number of all matches, <code>null</code> if unknown.
	 * @param hasMore
	 *        Whether there are matches beyond {@link #values()}.
	 */
	public record Completion(List<String> values, Integer total, boolean hasMore) {

		/**
		 * Creates a {@link Completion}.
		 */
		public Completion {
			values = List.copyOf(values);
		}

		/**
		 * All matches, completely listed.
		 */
		public static Completion of(List<String> values) {
			return new Completion(values, Integer.valueOf(values.size()), false);
		}
	}

}
