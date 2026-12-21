/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.message;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Names a tool that the result of a tool call makes available to the model.
 *
 * <p>
 * A provider that defers the definitions of tools
 * ({@link com.top_logic.ai.core.provider.ToolLoading#DEFERRED}) shows the model the definition of the
 * tool at the position of the reference. A request to any other provider contains no references,
 * there the tools array alone says which tools exist. The history always holds them, so that a
 * conversation can change the provider.
 * </p>
 *
 * @param toolName
 *        The name of the tool.
 *
 * @see ContentPart
 */
public record ToolReferenceContent(String toolName) implements ContentPart {

	/**
	 * Creates a {@link ToolReferenceContent}.
	 */
	public ToolReferenceContent {
		Objects.requireNonNull(toolName, "Tool name must not be null.");
		if (toolName.isEmpty()) {
			throw new IllegalArgumentException("Tool name must not be empty.");
		}
	}

	/**
	 * The names of the tools the given parts reference, in order.
	 */
	public static List<String> names(Collection<? extends ContentPart> parts) {
		List<String> names = new ArrayList<>();
		for (ContentPart part : parts) {
			if (part instanceof ToolReferenceContent reference) {
				names.add(reference.toolName());
			}
		}
		return names;
	}

	/**
	 * The names of the tools the result of a tool call references, in order.
	 */
	public static List<String> names(Message message) {
		return message instanceof ToolResultMessage result && result.state() instanceof ToolState.Completed completed
			? names(completed.content())
			: List.of();
	}

	/**
	 * The names of all tools the tool results of a conversation reference.
	 */
	public static Set<String> namesIn(Collection<? extends Message> messages) {
		Set<String> names = new LinkedHashSet<>();
		for (Message message : messages) {
			names.addAll(names(message));
		}
		return names;
	}

	/**
	 * The content of a tool result that consists of a text and references to the tools it makes
	 * available.
	 *
	 * @return The empty list for a result without references: its text says everything.
	 */
	public static List<ContentPart> resultContent(String text, Collection<String> toolNames) {
		if (toolNames.isEmpty()) {
			return List.of();
		}
		List<ContentPart> content = new ArrayList<>(toolNames.size() + 1);
		content.add(new TextContent(text));
		for (String toolName : toolNames) {
			content.add(new ToolReferenceContent(toolName));
		}
		return content;
	}
}
