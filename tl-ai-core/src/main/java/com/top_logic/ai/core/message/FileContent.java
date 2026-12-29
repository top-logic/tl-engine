/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.message;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * A stored file within a message whose content no model reads.
 *
 * <p>
 * The model is given the {@link #text() text} that describes the file, never its content. It can pass
 * the file on by its {@link #fileId() identifier}.
 * </p>
 *
 * @param fileId
 *        The identifier of the stored file, as the tools accept it.
 * @param name
 *        The file name, {@code null} if it is not known; a blank name is an unknown one.
 * @param mediaType
 *        The MIME type of the file in its {@link ImageContent#normalizeMediaType(String) canonical}
 *        form; one that is missing or malformed becomes {@value #UNKNOWN_MEDIA_TYPE}.
 * @param size
 *        The number of bytes of the file, {@link #UNKNOWN_SIZE} if it is not known.
 *
 * @see ContentPart
 */
public record FileContent(String fileId, String name, String mediaType, long size) implements ContentPart {

	/** The {@link #mediaType()} of a file whose type is not known. */
	public static final String UNKNOWN_MEDIA_TYPE = "application/octet-stream";

	/** The {@link #size()} of a file whose size is not known. */
	public static final long UNKNOWN_SIZE = -1;

	private static final Pattern MEDIA_TYPE = Pattern.compile("[\\w.+!#$&^-]{1,127}/[\\w.+!#$&^-]{1,127}");

	/**
	 * Creates a {@link FileContent}.
	 */
	public FileContent {
		Objects.requireNonNull(fileId, "File identifier must not be null.");
		name = AttachmentNames.knownOrNull(name);
		mediaType = ImageContent.normalizeMediaType(mediaType);
		if (!MEDIA_TYPE.matcher(mediaType).matches()) {
			mediaType = UNKNOWN_MEDIA_TYPE;
		}
		size = Math.max(UNKNOWN_SIZE, size);
	}

	/**
	 * What the model is told about the file: its name, identifier, type and size, that its content is
	 * not part of the message, and that a tool may read it.
	 *
	 * <p>
	 * The text names no tool, since the tools of the run are not known here.
	 * </p>
	 */
	public String text() {
		return AttachmentNames.line(name, fileId) + " a file of type " + mediaType
			+ (size == UNKNOWN_SIZE ? "" : " with " + size + " bytes")
			+ ". Its content is not part of this message. To read it, pass the identifier to a tool that takes a"
			+ " file. Only if you have no such tool, or the tool refuses this type of file, tell the user that you"
			+ " cannot read the content.";
	}
}
