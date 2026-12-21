/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.message;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Lifecycle state of a tool execution.
 *
 * <p>Tools transition through: {@link Pending} &#x2192; {@link Running} &#x2192;
 * {@link Completed} or {@link Failed}. The agent loop uses these states for
 * error recovery (detecting interrupted tools) and compaction (clearing old results).</p>
 *
 * @see ToolResultMessage
 */
public sealed interface ToolState
		permits ToolState.Pending, ToolState.Running, ToolState.Completed, ToolState.Failed {

	/**
	 * Tool call requested by LLM but not yet started.
	 *
	 * @param arguments raw JSON arguments from the LLM
	 */
	record Pending(String arguments) implements ToolState {
		public Pending {
			Objects.requireNonNull(arguments, "Arguments must not be null.");
		}
	}

	/**
	 * Tool execution in progress.
	 *
	 * @param arguments raw JSON arguments from the LLM
	 * @param startTime when execution started
	 */
	record Running(String arguments, Instant startTime) implements ToolState {
		public Running {
			Objects.requireNonNull(arguments, "Arguments must not be null.");
			Objects.requireNonNull(startTime, "Start time must not be null.");
		}
	}

	/**
	 * Tool execution completed successfully.
	 *
	 * @param result         the tool's output (string)
	 * @param startTime      when execution started
	 * @param endTime        when execution completed
	 * @param compacted      true if the result was cleared during context compaction
	 * @param summary        optional compact summary for compaction, or {@code null}
	 * @param truncationHint per-tool max chars before truncation, or {@code -1} for global default
	 * @param content        the parts the model perceives instead of {@code result}, or empty for a
	 *                       text-only result. Providers that support non-text content inside a tool
	 *                       result render these natively; {@code result} stays the text-only
	 *                       projection used for logging, compaction and token accounting
	 */
	record Completed(String result, Instant startTime, Instant endTime,
			boolean compacted, String summary, int truncationHint,
			List<ContentPart> content) implements ToolState {

		/**
		 * Convenience constructor for call sites that do not supply summary or truncation hint.
		 */
		public Completed(String result, Instant startTime, Instant endTime, boolean compacted) {
			this(result, startTime, endTime, compacted, null, -1);
		}

		/**
		 * Convenience constructor for a text-only result.
		 */
		public Completed(String result, Instant startTime, Instant endTime, boolean compacted,
				String summary, int truncationHint) {
			this(result, startTime, endTime, compacted, summary, truncationHint, List.of());
		}

		/** */
		public Completed {
			Objects.requireNonNull(result, "Result must not be null.");
			Objects.requireNonNull(startTime, "Start time must not be null.");
			Objects.requireNonNull(endTime, "End time must not be null.");
			content = content == null ? List.of() : List.copyOf(content);
		}
	}

	/**
	 * Tool execution failed.
	 *
	 * @param error     error message
	 * @param startTime when execution started
	 * @param endTime   when the failure was recorded
	 * @param synthetic {@code true} if this failure has nothing for the turn's transaction to take
	 *                  back, so that it must not by itself trigger an end-of-turn rollback. Two
	 *                  kinds of failure qualify: one whose tool body never ran (unresolvable
	 *                  arguments, unknown tool, a denied call), and one a tool
	 *                  {@link com.top_logic.ai.tool.api.ToolResult#failure(String) reported}
	 *                  instead of throwing, which is how a tool says the call failed without
	 *                  claiming that the turn's other writes are now wrong
	 */
	record Failed(String error, Instant startTime, Instant endTime, boolean synthetic) implements ToolState {

		/** The {@link #error()} of a failure that gave no reason: a provider refuses an empty one. */
		public static final String UNKNOWN_ERROR = "Unknown error";

		public Failed {
			Objects.requireNonNull(error, "Error must not be null.");
			if (error.isBlank()) {
				error = UNKNOWN_ERROR;
			}
			Objects.requireNonNull(startTime, "Start time must not be null.");
			Objects.requireNonNull(endTime, "End time must not be null.");
		}

		/**
		 * Convenience constructor for a genuine execution failure — the tool ran (or may have
		 * run) and could have produced side effects.
		 */
		public Failed(String error, Instant startTime, Instant endTime) {
			this(error, startTime, endTime, false);
		}
	}
}
