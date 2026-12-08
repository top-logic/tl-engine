/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.backend;

/**
 * Which functions of the chat beyond sending a message a conversation's answerer supports.
 *
 * <p>
 * The framework's own agent supports all of them ({@link #INTERNAL}). A
 * {@link ConversationBackend} states what it can do; the chat offers a function the backend does
 * not support neither in the browser nor through its requests.
 * </p>
 *
 * <p>
 * The browser learns them with the conversation's transcript
 * ({@link com.top_logic.ai.chat.api.ChatTranscripts}) and with every send, and hides what is not
 * supported. The server refuses a regenerate and an edit that the backend does not support, and a
 * message with files its {@link #attachments() policy} does not allow. A choice of agent, model, effort or MCP servers
 * sent anyway is not refused: a backend runs no agent of this application and does not read them.
 * </p>
 *
 * @param regenerate
 *        Whether an answer can be produced again for the same message.
 * @param editMessages
 *        Whether the conversation can be truncated at a message, which editing a sent message
 *        does.
 * @param agentPicker
 *        Whether the user can choose the agent that answers.
 * @param modelPicker
 *        Whether the user can choose the model.
 * @param effortPicker
 *        Whether the user can choose the thinking effort.
 * @param mcpPicker
 *        Whether the user can choose the MCP servers attached to the run.
 * @param attachments
 *        Which files a message may carry; {@link AttachmentPolicy#NONE} for none.
 * @param approvals
 *        Whether the run asks the user for approvals and answers to questions in the chat.
 */
public record BackendFeatures(boolean regenerate, boolean editMessages, boolean agentPicker,
		boolean modelPicker, boolean effortPicker, boolean mcpPicker, AttachmentPolicy attachments,
		boolean approvals) {

	/**
	 * Creates {@link BackendFeatures}.
	 */
	public BackendFeatures {
		if (attachments == null) {
			attachments = AttachmentPolicy.NONE;
		}
	}

	/**
	 * Every function: what the framework's own agent supports, with the files the language model
	 * reads.
	 *
	 * <p>
	 * The files the framework's own agent takes are those of
	 * {@link com.top_logic.ai.chat.view.ChatService#internalFeatures()}, which the application configures.
	 * </p>
	 */
	public static final BackendFeatures INTERNAL =
		new BackendFeatures(true, true, true, true, true, true, AttachmentPolicy.MODEL_READABLE, true);

	/**
	 * These features with the given files a message may carry.
	 */
	public BackendFeatures withAttachments(AttachmentPolicy policy) {
		return new BackendFeatures(regenerate, editMessages, agentPicker, modelPicker, effortPicker, mcpPicker,
			policy, approvals);
	}

	/** Sending a message and nothing beyond. */
	public static final BackendFeatures NONE =
		new BackendFeatures(false, false, false, false, false, false, AttachmentPolicy.NONE, false);

}
