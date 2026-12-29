/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.session;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import com.top_logic.ai.core.execution.model.AgentFile;
import com.top_logic.ai.core.message.AttachmentNames;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.ContentPartReplacer;
import com.top_logic.ai.core.message.FileContent;
import com.top_logic.ai.core.message.ImageContent;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.PdfContent;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.provider.DataUris;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.tools.perception.BinaryPerception;
import com.top_logic.basic.Logger;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataSource;

/**
 * Translates the stored files of a message into what the model is given.
 *
 * <p>
 * Used when a message is sent and when its conversation is rebuilt by {@link ConversationLogReplay}, so
 * that the model gets the same content both times.
 * </p>
 */
public final class AttachedFiles {

	private static final String PDF_MEDIA_TYPE = "application/pdf";

	/** How many bytes of a file are enough to recognize its {@link BinaryPerception#sniff(byte[]) type}. */
	private static final int HEADER_BYTES = 16;

	private AttachedFiles() {
		// Static utility.
	}

	/**
	 * The entry of a conversation log for the given file.
	 */
	public static Part.FilePart part(AgentFile file) {
		BinaryDataSource content = file.getFile();
		return new Part.FilePart(UUID.randomUUID().toString(), Instant.now(), ReadFilter.idOf(file), file.getName(),
			content == null ? FileContent.UNKNOWN_MEDIA_TYPE : ImageContent.normalizeMediaType(content.getContentType()),
			content == null ? 0 : content.getSize());
	}

	/**
	 * What the model is given of the given file: an {@link ImageContent} or a {@link PdfContent} if it
	 * may read the content, a {@link FileContent} if not, and a {@link TextContent} saying so if the
	 * file is not available.
	 *
	 * @param files
	 *        The files of the conversation the entry belongs to.
	 */
	public static ContentPart content(ConversationFiles files, Part.FilePart file) {
		return content(files, file.fileId(), file.name(), file.mediaType());
	}

	/**
	 * The given messages with the content of the files that are only referred to.
	 *
	 * <p>
	 * A stored message refers to a file by a {@link FileContent}, also if the model reads its content.
	 * </p>
	 *
	 * @param files
	 *        The files of the conversation the messages belong to.
	 */
	static List<Message> resolve(ConversationFiles files, List<Message> messages) {
		return ContentPartReplacer.replace(messages, FileContent.class,
			file -> List.of(content(files, file.fileId(), file.name(), file.mediaType())));
	}

	private static ContentPart content(ConversationFiles files, String fileId, String name, String declaredType) {
		try {
			BinaryData data = files.file(fileId);
			if (data != null) {
				return content(data, fileId, name, declaredType);
			}
		} catch (IOException | RuntimeException ex) {
			Logger.error("Cannot read file " + fileId + " of a conversation: " + ex.getMessage(), ex,
				AttachedFiles.class);
		}
		return new TextContent(AttachmentNames.unavailable(name, fileId));
	}

	private static ContentPart content(BinaryData data, String fileId, String name, String declaredType)
			throws IOException {
		String mediaType =
			ImageContent.normalizeMediaType(BinaryPerception.resolveContentType(header(data), declaredType));
		boolean image = ImageContent.isAccepted(mediaType);
		if (image || PDF_MEDIA_TYPE.equals(mediaType)) {
			byte[] bytes = StreamUtilities.readStreamContents(data);
			if (bytes.length > 0) {
				String base64 = Base64.getEncoder().encodeToString(bytes);
				return image
					? new ImageContent(DataUris.base64DataUri(mediaType, base64), mediaType, name, fileId)
					: new PdfContent(base64, mediaType, name, fileId);
			}
		}
		return new FileContent(fileId, name, mediaType, data.getSize());
	}

	private static byte[] header(BinaryData data) throws IOException {
		try (InputStream in = data.getStream()) {
			return in.readNBytes(HEADER_BYTES);
		}
	}

}
