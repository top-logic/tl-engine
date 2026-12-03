/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.approval;

import java.util.concurrent.CompletableFuture;

/**
 * A pending user interaction request that blocks agent execution until the user responds.
 *
 * <p>
 * Generalizes the former {@code ApprovalRequest} to support multiple interaction types:
 * approval (approve/reject), free text input, and option selection.
 * </p>
 */
public class UserInteractionRequest {

	/**
	 * The {@link #getType() type} of a request that asks the person to sign in at an MCP server.
	 *
	 * @see #getSignIn()
	 */
	public static final String TYPE_SIGN_IN = "sign_in";

	/**
	 * The response that completes a {@link #TYPE_SIGN_IN sign-in request} once the person is signed
	 * in. Every other response ends the request without a sign-in.
	 */
	public static final String SIGNED_IN = "signed_in";

	/**
	 * The response that ends a request because the person or the stop of the run cancelled it.
	 */
	public static final String CANCELLED = "cancelled";

	/**
	 * The response that ends a request whose time ran out.
	 */
	public static final String TIMEOUT = "timeout";

	private final String _id;
	private final String _question;
	private final String _header;
	private final String _type;
	private final String _options;
	private final boolean _multiSelect;
	private final long _createdAt;
	private final CompletableFuture<String> _future;
	private final InteractionAsker _askedBy;

	private final SignInRequest _signIn;

	/**
	 * What the user typed instead of, or beside, the offered options; see {@link #getOwnWords()}.
	 *
	 * <p>
	 * Written by {@link UserInteractionStore#resolve(String, String, String)} before the future is
	 * completed, so the thread that wakes up on the future reads it.
	 * </p>
	 */
	private volatile String _ownWords;

	/**
	 * Creates a new {@link UserInteractionRequest}.
	 *
	 * @param id        Unique request identifier (e.g. {@code "interaction-1"}).
	 * @param question  The question to present to the user.
	 * @param header    Short label (e.g. {@code "Approval"}, {@code "Clarify"}).
	 * @param type      Interaction type: {@code "approval"}, {@code "text"}, or {@code "choice"}.
	 * @param options     For {@code "choice"}: JSON array of options. {@code null} for other types.
	 * @param multiSelect For {@code "choice"}: whether multiple selections are allowed.
	 * @param createdAt   Creation timestamp in milliseconds.
	 * @param future      The future the agent thread blocks on. Completed with the user's response string.
	 */
	public UserInteractionRequest(String id, String question, String header, String type,
			String options, boolean multiSelect, long createdAt, CompletableFuture<String> future) {
		this(id, question, header, type, options, multiSelect, createdAt, future, null);
	}

	/**
	 * Creates a new {@link UserInteractionRequest} that names who asks.
	 *
	 * @param askedBy
	 *        The background subagent asking, or <code>null</code> for the run the user started.
	 * @see #UserInteractionRequest(String, String, String, String, String, boolean, long,
	 *      CompletableFuture)
	 */
	public UserInteractionRequest(String id, String question, String header, String type,
			String options, boolean multiSelect, long createdAt, CompletableFuture<String> future,
			InteractionAsker askedBy) {
		this(id, question, header, type, options, multiSelect, createdAt, future, askedBy, null);
	}

	private UserInteractionRequest(String id, String question, String header, String type,
			String options, boolean multiSelect, long createdAt, CompletableFuture<String> future,
			InteractionAsker askedBy, SignInRequest signIn) {
		_signIn = signIn;
		_askedBy = askedBy;
		_id = id;
		_question = question;
		_header = header;
		_type = type;
		_options = options;
		_multiSelect = multiSelect;
		_createdAt = createdAt;
		_future = future;
	}

	/**
	 * Creates a request that asks the person to sign in at an MCP server.
	 *
	 * @see UserInteractionStore#createSignInRequest(SignInRequest, String, String)
	 */
	static UserInteractionRequest signIn(String id, SignInRequest signIn, String question, String header,
			long createdAt, CompletableFuture<String> future, InteractionAsker askedBy) {
		return new UserInteractionRequest(id, question, header, TYPE_SIGN_IN, null, false, createdAt, future,
			askedBy, signIn);
	}

	/** Unique request identifier. */
	public String getId() { return _id; }

	/** The question to present. */
	public String getQuestion() { return _question; }

	/** Short label for the interaction. */
	public String getHeader() { return _header; }

	/** Interaction type: "text", "choice", or {@link #TYPE_SIGN_IN}. */
	public String getType() { return _type; }

	/** For "choice": JSON array of options. Null for other types. */
	public String getOptions() { return _options; }

	/** For "choice": whether multiple selections are allowed. */
	public boolean isMultiSelect() { return _multiSelect; }

	/** Creation timestamp in milliseconds. */
	public long getCreatedAt() { return _createdAt; }

	/** The future the agent thread blocks on. */
	public CompletableFuture<String> getFuture() { return _future; }

	/**
	 * The background subagent that asks, or <code>null</code> when the run the user started asks.
	 *
	 * @see UserInteractionStore#asker()
	 */
	public InteractionAsker getAskedBy() { return _askedBy; }

	/**
	 * For "choice": what the user wrote in their own words, instead of picking an option or beside
	 * the options they picked; <code>null</code> if they wrote nothing.
	 *
	 * <p>
	 * Kept apart from the response string the future completes with, so that the answer can say which
	 * part the user picked and which part the user wrote - a typed text is not one of the labels.
	 * </p>
	 */
	public String getOwnWords() { return _ownWords; }

	/**
	 * For a {@link #TYPE_SIGN_IN sign-in request}: the server and the texts of the card;
	 * <code>null</code> for every other request.
	 */
	public SignInRequest getSignIn() { return _signIn; }

	/** @see #getOwnWords() */
	void setOwnWords(String ownWords) { _ownWords = ownWords; }
}
