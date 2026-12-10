/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.approval;

import java.util.List;

/**
 * A pending user interaction request that blocks agent execution until the user responds.
 *
 * <p>
 * Generalizes the former {@code ApprovalRequest} to support multiple interaction types:
 * approval (approve/reject), free text input, and option selection.
 * </p>
 *
 * @see UserInteractionStore#await(String, java.time.Duration)
 */
public class UserInteractionRequest {

	private final String _id;
	private final String _question;
	private final String _header;
	private final String _type;
	private final List<InteractionOption> _options;
	private final boolean _multiSelect;
	private final long _createdAt;
	private final InteractionAsker _askedBy;

	/**
	 * Creates a new {@link UserInteractionRequest}.
	 *
	 * @param id          Unique request identifier (e.g. {@code "interaction-1"}).
	 * @param question    The question to present to the user.
	 * @param header      Short label (e.g. {@code "Approval"}, {@code "Clarify"}).
	 * @param type        Interaction type: {@code "approval"}, {@code "text"}, or {@code "choice"}.
	 * @param options     For {@code "choice"}: the options to pick from; empty for other types.
	 * @param multiSelect For {@code "choice"}: whether multiple selections are allowed.
	 * @param createdAt   Creation timestamp in milliseconds.
	 * @param askedBy     The background subagent asking, or <code>null</code> for the run the user
	 *                    started.
	 */
	public UserInteractionRequest(String id, String question, String header, String type,
			List<InteractionOption> options, boolean multiSelect, long createdAt, InteractionAsker askedBy) {
		_askedBy = askedBy;
		_id = id;
		_question = question;
		_header = header;
		_type = type;
		_options = List.copyOf(options);
		_multiSelect = multiSelect;
		_createdAt = createdAt;
	}

	/** Unique request identifier. */
	public String getId() { return _id; }

	/** The question to present. */
	public String getQuestion() { return _question; }

	/** Short label for the interaction. */
	public String getHeader() { return _header; }

	/** Interaction type: "approval", "text", or "choice". */
	public String getType() { return _type; }

	/**
	 * For "choice": the options to pick from, in the order the model wrote them. Empty for other
	 * types.
	 */
	public List<InteractionOption> getOptions() { return _options; }

	/** For "choice": whether multiple selections are allowed. */
	public boolean isMultiSelect() { return _multiSelect; }

	/** Creation timestamp in milliseconds. */
	public long getCreatedAt() { return _createdAt; }

	/**
	 * The background subagent that asks, or <code>null</code> when the run the user started asks.
	 *
	 * @see UserInteractionStore#asker()
	 */
	public InteractionAsker getAskedBy() { return _askedBy; }
}
