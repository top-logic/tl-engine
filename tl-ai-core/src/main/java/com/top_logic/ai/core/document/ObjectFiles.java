/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.document;

import java.util.List;

import com.top_logic.ai.core.execution.model.AgentFile;
import com.top_logic.ai.core.execution.model.GeneratedDocument;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.tools.model.TidResolver;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.model.TLObject;

/**
 * The model objects that stand for a file, and the file each one stands for.
 *
 * <p>
 * A tool takes a file by the identifier of such an object: an {@link AgentFile}, a file a user gave
 * to the agent, or a {@link GeneratedDocument}, a document an agent wrote for the user.
 * </p>
 *
 * @see TidResolver#resolveFile(String, ModelSecurity)
 */
public final class ObjectFiles {

	private ObjectFiles() {
		// Static utility.
	}

	/**
	 * The file the given object stands for, as far as the given rights allow reading it.
	 *
	 * <ul>
	 * <li>An {@link AgentFile}: its stored file.</li>
	 * <li>A {@link GeneratedDocument}: the file stored with it, otherwise its export to its default
	 * format.</li>
	 * </ul>
	 *
	 * <p>
	 * The caller checks that the object itself may be read; this method checks the attribute the file
	 * is taken from.
	 * </p>
	 *
	 * @param object
	 *        The object to take the file from.
	 * @param security
	 *        The rights of the run's principal.
	 * @return The file, <code>null</code> if the object stands for no file, has none or the principal
	 *         may not read it.
	 */
	public static BinaryData fileOf(TLObject object, ModelSecurity security) {
		if (object instanceof AgentFile agentFile) {
			BinaryDataSource file = mayRead(object, AgentFile.FILE_ATTR, security) ? agentFile.getFile() : null;
			return file == null ? null : file.toData();
		}
		if (object instanceof GeneratedDocument document) {
			if (document.getFile() != null) {
				return mayRead(object, GeneratedDocument.FILE_ATTR, security) ? GeneratedDocuments.file(document)
					: null;
			}
			List<DocumentFormat> formats = GeneratedDocuments.formats(document);
			return formats.isEmpty() || !mayRead(object, GeneratedDocument.SOURCE_ATTR, security) ? null
				: GeneratedDocuments.export(document, formats.get(0));
		}
		return null;
	}

	private static boolean mayRead(TLObject object, String attribute, ModelSecurity security) {
		return security.canRead(object, object.tType().getPartOrFail(attribute));
	}

}
