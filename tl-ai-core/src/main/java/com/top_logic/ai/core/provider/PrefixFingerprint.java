/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.ai.core.message.HistoryDigest;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.ThinkingContent;
import com.top_logic.ai.core.message.ToolReferenceContent;
import com.top_logic.ai.tool.api.ToolSchema;

/**
 * Fingerprint of what a request contains in front of an answer of the model: the system prompt, the
 * tools and the messages, each as they are sent.
 *
 * <p>
 * An answer is stamped with the fingerprint of the request it answers, see
 * {@link ThinkingContent#prefixFingerprint()}. A later request in which the same answer is preceded by
 * something else yields another fingerprint at that point.
 * </p>
 *
 * <p>
 * Options of the request that do not change what precedes an answer are not covered: the model, the
 * tool choice, the thinking effort, the output limit and the placement of cache breakpoints.
 * </p>
 */
public final class PrefixFingerprint {

	/**
	 * Version of what the fingerprint covers; part of every {@link #value() value}.
	 *
	 * <p>
	 * To be incremented whenever the projection {@link HistoryDigest#sent(String)} or the fields added here
	 * change. Stored values of another version match nothing, so the thinking stamped with them is not
	 * replayed.
	 * </p>
	 */
	public static final int VERSION = 1;

	private static final String VALUE_PREFIX = "v" + VERSION + ":";

	private static final String SEED = "tl-ai/request-prefix/v" + VERSION;

	private final HistoryDigest _digest = HistoryDigest.sent(SEED);

	/** The deferred tools by name. */
	private final Map<String, ToolSchema> _deferred = new HashMap<>();

	/**
	 * Creates the {@link PrefixFingerprint} of a request without messages.
	 *
	 * @param systemPrompt
	 *        The system prompt as sent; <code>null</code> or empty for none.
	 * @param tools
	 *        The tools as sent, in their order.
	 * @param deferredTools
	 *        Names of the tools that are {@link ProviderRequest#deferredTools() deferred}. They precede
	 *        nothing until a message references them.
	 */
	public PrefixFingerprint(String systemPrompt, List<ToolSchema> tools, Set<String> deferredTools) {
		_digest.field(systemPrompt == null ? "" : systemPrompt);
		List<ToolSchema> ordinary = new ArrayList<>(tools.size());
		for (ToolSchema tool : tools) {
			if (deferredTools.contains(tool.name())) {
				_deferred.put(tool.name(), tool);
			} else {
				ordinary.add(tool);
			}
		}
		_digest.field(Integer.toString(ordinary.size()));
		ordinary.forEach(this::definition);
	}

	/**
	 * Adds the next message that is sent.
	 *
	 * <p>
	 * A {@link ToolReferenceContent reference} stands for the definition of the tool at this place, so
	 * the definition is covered from here on.
	 * </p>
	 */
	public void add(Message message) {
		_digest.message(message);
		for (String toolName : ToolReferenceContent.names(message)) {
			ToolSchema tool = _deferred.get(toolName);
			if (tool != null) {
				definition(tool);
			}
		}
	}

	private void definition(ToolSchema tool) {
		_digest.field(tool.name());
		_digest.field(tool.description());
		_digest.field(tool.inputSchemaJson());
	}

	/**
	 * The fingerprint of everything added so far.
	 */
	public String value() {
		return VALUE_PREFIX + _digest.value();
	}
}
