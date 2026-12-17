/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools;

import java.util.List;
import java.util.Set;

import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.ToolReferenceContent;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.tool.api.ToolSchema;

/**
 * The tools of one request to a model.
 *
 * @param tools
 *        The tools of the request, in their order.
 * @param stableCount
 *        {@link ProviderRequest#stableToolCount()} of the request.
 * @param deferred
 *        {@link ProviderRequest#deferredTools()} of the request.
 * @param loadedSkills
 *        {@link ToolRegistry#loadedSkills()} when the request is sent.
 * @param unloadedSkills
 *        The skills that were loaded until now and are not any more, because the conversation does not
 *        contain the references to their tools. The model has to be told, it may have read that they
 *        are loaded.
 *
 * @see ToolRegistry#offer(com.top_logic.ai.core.provider.ToolLoading, List, java.util.function.Predicate)
 */
public record ToolOffer(List<ToolSchema> tools, int stableCount, Set<String> deferred, List<String> loadedSkills,
		List<String> unloadedSkills) {

	/**
	 * The tools the model sees in a request with the given messages: all but the deferred ones that no
	 * message references.
	 */
	public List<ToolSchema> visible(List<Message> messages) {
		if (deferred.isEmpty()) {
			return tools;
		}
		Set<String> referenced = ToolReferenceContent.namesIn(messages);
		return tools.stream()
			.filter(tool -> !deferred.contains(tool.name()) || referenced.contains(tool.name()))
			.toList();
	}
}
