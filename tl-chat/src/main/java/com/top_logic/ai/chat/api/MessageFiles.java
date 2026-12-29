/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.api;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.ai.chat.api.messages.ChatSessionDetailResponse;
import com.top_logic.ai.chat.api.messages.MessageFileDto;
import com.top_logic.ai.core.document.ObjectFiles;
import com.top_logic.ai.core.execution.model.AgentFile;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.message.ImageContent;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.persist.messages.FilePartDto;
import com.top_logic.ai.core.session.persist.messages.PersistedPart;
import com.top_logic.ai.core.session.persist.messages.PersistedTurn;
import com.top_logic.ai.core.tools.model.TidResolver;
import com.top_logic.ai.core.tools.perception.BinaryPerception;
import com.top_logic.basic.Logger;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataSourceProxy;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;

/**
 * The files of the messages of a chat, as the browser shows and reads them.
 *
 * <p>
 * Who may read a file is decided by the read right of the model on the file, which a reader of the
 * chat has.
 * </p>
 */
public final class MessageFiles {

	private MessageFiles() {
		// Static utility.
	}

	/** The given files as the browser gets them. */
	public static List<MessageFileDto> describe(List<Part.FilePart> files) {
		List<MessageFileDto> result = new ArrayList<>(files.size());
		for (Part.FilePart file : files) {
			result.add(MessageFileDto.create()
				.setFileId(file.fileId())
				.setName(file.name() == null ? "" : file.name())
				.setMediaType(file.mediaType())
				.setSize(file.size()));
		}
		return result;
	}

	/**
	 * The content of the file with the given identifier, <code>null</code> if there is none the account
	 * may read. The answer does not tell a deleted file from one that is not readable.
	 *
	 * <p>
	 * The content type is the one of a {@link #isPicture(BinaryData) picture} only if the content is
	 * one. What the browser that uploaded the file declared does not matter for that.
	 * </p>
	 */
	public static BinaryData content(Person account, String fileId) {
		BinaryData data;
		try {
			data = TidResolver.resolveFile(fileId, ModelSecurity.forAccount(account));
		} catch (IllegalArgumentException ex) {
			// No file, or none for this account.
			return null;
		}
		String detected;
		try {
			detected = BinaryPerception.sniff(BinaryPerception.header(data));
		} catch (IOException ex) {
			Logger.error("Cannot read the file '" + fileId + "' of a message.", ex, MessageFiles.class);
			return null;
		}
		if (ImageContent.isAccepted(detected)) {
			return withContentType(data, detected);
		}
		return isPicture(data) ? withContentType(data, BinaryData.CONTENT_TYPE_OCTET_STREAM) : data;
	}

	private static BinaryData withContentType(BinaryData data, String contentType) {
		if (contentType.equals(data.getContentType())) {
			return data;
		}
		return new BinaryDataSourceProxy(data) {
			@Override
			public String getContentType() {
				return contentType;
			}
		};
	}

	/**
	 * Whether the browser may display the given {@link #content(Person, String) content} itself: only
	 * the pictures of {@link ImageContent#ACCEPTED_MEDIA_TYPES}, which cannot hold a script.
	 */
	public static boolean isPicture(BinaryData content) {
		return ImageContent.isAccepted(content.getContentType());
	}

	/**
	 * The identifiers of the files in the given turns the account cannot read.
	 *
	 * @param session
	 *        The chat of the turns.
	 *
	 * @see ChatSessionDetailResponse#getMissingFiles()
	 */
	static List<String> missing(TLObject session, Person account, List<PersistedTurn> turns) {
		Set<String> result = new LinkedHashSet<>();
		for (PersistedTurn turn : turns) {
			for (PersistedPart part : turn.getUserParts()) {
				FilePartDto file = part.getFileData();
				if (file != null) {
					result.add(file.getFileId());
				}
			}
		}
		if (!result.isEmpty() && session instanceof AgentSession chat) {
			ModelSecurity security = ModelSecurity.forAccount(account);
			for (AgentFile file : chat.getFiles()) {
				String id = ReadFilter.idOf(file);
				if (result.contains(id) && !file.isExpired() && security.canRead(file)
					&& ObjectFiles.fileOf(file, security) != null) {
					result.remove(id);
				}
			}
		}
		return List.copyOf(result);
	}

}
