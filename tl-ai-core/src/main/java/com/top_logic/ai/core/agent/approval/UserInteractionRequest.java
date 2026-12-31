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

	/**
	 * The {@link #getType() type} of a request that asks the person to sign in at an MCP server.
	 *
	 * @see #getSignIn()
	 */
	public static final String TYPE_SIGN_IN = "sign_in";

	/**
	 * The {@link #getType() type} of a request that shows a question of an MCP server.
	 *
	 * @see #getElicitation()
	 */
	public static final String TYPE_ELICITATION = "elicitation";

	/**
	 * The {@link InteractionAnswer#response() response} that ends a {@link #TYPE_SIGN_IN sign-in
	 * request} once the person is signed in. Every other end of the request is no sign-in.
	 */
	public static final String SIGNED_IN = "signed_in";

	/**
	 * What the return from the page of a service reports when the person refused the sign-in
	 * there. It ends the request as {@link InteractionAnswer#cancelled()}.
	 */
	public static final String CANCELLED = "cancelled";

	private final String _id;
	private final String _question;
	private final String _header;
	private final String _type;
	private final List<InteractionOption> _options;
	private final boolean _multiSelect;
	private final long _createdAt;
	private final InteractionAsker _askedBy;

	private final SignInRequest _signIn;

	private final ElicitationRequest _elicitation;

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
		this(id, question, header, type, options, multiSelect, createdAt, askedBy, null, null);
	}

	private UserInteractionRequest(String id, String question, String header, String type,
			List<InteractionOption> options, boolean multiSelect, long createdAt, InteractionAsker askedBy,
			SignInRequest signIn, ElicitationRequest elicitation) {
		_signIn = signIn;
		_elicitation = elicitation;
		_askedBy = askedBy;
		_id = id;
		_question = question;
		_header = header;
		_type = type;
		_options = List.copyOf(options);
		_multiSelect = multiSelect;
		_createdAt = createdAt;
	}

	/**
	 * Creates a request that asks the person to sign in at an MCP server.
	 *
	 * @see UserInteractionStore#createSignInRequest(SignInRequest, String, String)
	 */
	static UserInteractionRequest signIn(String id, SignInRequest signIn, String question, String header,
			long createdAt, InteractionAsker askedBy) {
		return new UserInteractionRequest(id, question, header, TYPE_SIGN_IN, List.of(), false, createdAt, askedBy,
			signIn, null);
	}

	/**
	 * Creates a request that shows a question of an MCP server.
	 *
	 * @see UserInteractionStore#createElicitation(ElicitationRequest, String)
	 */
	static UserInteractionRequest elicitation(String id, ElicitationRequest elicitation, String header,
			long createdAt, InteractionAsker askedBy) {
		return new UserInteractionRequest(id, elicitation.getMessage(), header, TYPE_ELICITATION, List.of(), false,
			createdAt, askedBy, null, elicitation);
	}

	/** Unique request identifier. */
	public String getId() { return _id; }

	/** The question to present. */
	public String getQuestion() { return _question; }

	/** Short label for the interaction. */
	public String getHeader() { return _header; }

	/** Interaction type: "text", "choice", {@link #TYPE_SIGN_IN} or {@link #TYPE_ELICITATION}. */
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

	/**
	 * For a {@link #TYPE_SIGN_IN sign-in request}: the server and the texts of the card;
	 * <code>null</code> for every other request.
	 */
	public SignInRequest getSignIn() { return _signIn; }

	/**
	 * For a {@link #TYPE_ELICITATION question of an MCP server}: what the server asks;
	 * <code>null</code> for every other request.
	 */
	public ElicitationRequest getElicitation() { return _elicitation; }

	/**
	 * Whether only a card in the browser of the person answers this request: a sign-in, or a question
	 * of an MCP server. No text answers it, neither of the person nor of another agent.
	 */
	public boolean needsCard() { return _signIn != null || _elicitation != null; }
}
