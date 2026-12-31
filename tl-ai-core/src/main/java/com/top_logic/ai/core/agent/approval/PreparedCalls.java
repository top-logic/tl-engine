/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.approval;

import java.util.Map;
import java.util.WeakHashMap;

import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.execution.ExecutionHandle;
import com.top_logic.ai.tool.api.ToolExecutionContext;

/**
 * What the calls of a tool send, prepared before the user is asked.
 *
 * <p>
 * A tool that sends something in the name of the user prepares it when the card is made, and sends
 * exactly this after the approval: what the user was shown. A call without a prepared content was shown
 * to nobody and is refused by the tool.
 * </p>
 *
 * <p>
 * The content belongs to one call of one run. A run asks one question of a tool at a time, so the next
 * call replaces what a refused one left behind.
 * </p>
 *
 * @param <T>
 *        What a call sends.
 */
public final class PreparedCalls<T> {

	/** The prepared content by run. */
	private final Map<ExecutionHandle, Prepared<T>> _prepared = new WeakHashMap<>();

	/**
	 * Keeps what the call of the given context sends.
	 */
	public void put(ToolContext context, T content) {
		synchronized (_prepared) {
			_prepared.put(context.executionHandle(), new Prepared<>(context.toolCallId(), content));
		}
	}

	/**
	 * What was prepared for the call of the given context.
	 *
	 * @return <code>null</code> if nothing was prepared for exactly this call.
	 */
	public T get(ToolExecutionContext context) {
		if (!(context instanceof ToolContext toolContext)) {
			return null;
		}
		synchronized (_prepared) {
			return content(_prepared.get(toolContext.executionHandle()), toolContext);
		}
	}

	/**
	 * {@link #get(ToolExecutionContext) Gets} and forgets what was prepared for the call of the given
	 * context, so that it is sent once.
	 */
	public T take(ToolExecutionContext context) {
		if (!(context instanceof ToolContext toolContext)) {
			return null;
		}
		synchronized (_prepared) {
			return content(_prepared.remove(toolContext.executionHandle()), toolContext);
		}
	}

	private static <T> T content(Prepared<T> prepared, ToolContext context) {
		return prepared != null && prepared.toolCallId() != null
			&& prepared.toolCallId().equals(context.toolCallId()) ? prepared.content() : null;
	}

	private record Prepared<T>(String toolCallId, T content) {
		// Pure data.
	}

}
