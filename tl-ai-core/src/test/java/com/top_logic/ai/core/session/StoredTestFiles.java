/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.session;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;

/**
 * The files of a conversation in a test without a knowledge base.
 */
final class StoredTestFiles implements ConversationFiles {

	/** The content of every image, its magic bytes. */
	static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A };

	/** The content of every PDF. */
	static final byte[] PDF = "%PDF-1.7".getBytes(StandardCharsets.US_ASCII);

	private final Map<String, BinaryData> _files = new HashMap<>();

	private int _nextId = 1;

	/** Stores a file and answers its entry in the log. */
	Part.FilePart add(String name, String mediaType, byte[] content) {
		String fileId = "AgentFile:" + _nextId++;
		_files.put(fileId, BinaryDataFactory.createBinaryData(content, mediaType, name));
		return new Part.FilePart(UUID.randomUUID().toString(), Instant.now(), fileId, name, mediaType, content.length);
	}

	/** Deletes the file of the given entry. */
	void delete(Part.FilePart part) {
		_files.remove(part.fileId());
	}

	@Override
	public BinaryData file(String fileId) {
		return _files.get(fileId);
	}

}
