/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.tool.api;

import java.util.List;

import com.top_logic.basic.util.ResKey;

/**
 * What a call will send, as the person sees it who is asked to approve the call.
 *
 * <p>
 * The arguments of a call are what the model wrote. A tool that sends something else than its
 * arguments - a text it completes, files the arguments only name by their identifiers, a target from
 * the configuration - states here what is really sent. The card shows the texts and
 * names as they are: nothing is rendered, and invisible characters are made visible.
 * </p>
 *
 * @param title
 *        What the call does, e.g. "File an issue": the heading of the card in place of the name of the
 *        tool. <code>null</code> to show the name.
 * @param fields
 *        The texts, in the order they are shown.
 * @param files
 *        The files the call sends along.
 * @param staysInside
 *        Whether what a tool of mode {@link ToolMode#EXTERNAL} sends stays in this application, because
 *        the configured target is a part of it: the card then does not say that data leaves the
 *        application.
 *
 * @see Tool#approvalPreview(java.util.Map, ToolExecutionContext)
 */
public record ApprovalPreview(ResKey title, List<Field> fields, List<File> files, boolean staysInside) {

	/**
	 * Creates an {@link ApprovalPreview}.
	 */
	public ApprovalPreview {
		fields = List.copyOf(fields);
		files = List.copyOf(files);
	}

	/**
	 * Creates an {@link ApprovalPreview} of a call that does not {@link #staysInside() stay inside}.
	 */
	public ApprovalPreview(ResKey title, List<Field> fields, List<File> files) {
		this(title, fields, files, false);
	}

	/**
	 * Creates an {@link ApprovalPreview} without a title.
	 */
	public ApprovalPreview(List<Field> fields, List<File> files) {
		this(null, fields, files);
	}

	/**
	 * A text of an {@link ApprovalPreview}.
	 *
	 * @param label
	 *        What the text is, e.g. the title.
	 * @param text
	 *        The complete text, exactly as it is sent.
	 */
	public record Field(ResKey label, String text) {
		// Pure data.
	}

	/**
	 * A file of an {@link ApprovalPreview}.
	 *
	 * @param name
	 *        The name the file is sent with.
	 * @param size
	 *        The number of its bytes.
	 * @param contentType
	 *        Its content type.
	 * @param fileId
	 *        The identifier of the stored file in the conversation, by which the card shows a picture;
	 *        <code>null</code> for a file that is not stored.
	 * @param note
	 *        What the person has to know about the content; <code>null</code> for nothing.
	 */
	public record File(String name, long size, String contentType, String fileId, ResKey note) {
		// Pure data.
	}

}
