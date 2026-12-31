/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;

import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.execution.model.AgentFile;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;

/**
 * The files of the conversation of a run, for a tool that sends them somewhere.
 */
public final class ConversationFiles {

	private ConversationFiles() {
		// Static utility.
	}

	/**
	 * The conversation the run belongs to, also for the run of a sub-agent.
	 *
	 * @return <code>null</code> for a run without a conversation, or one its user must not read.
	 */
	public static AgentSession session(ToolContext context) {
		String id = context.runInfo().root().conversationId();
		if (isBlank(id)) {
			id = context.runInfo().conversationId();
		}
		AgentSession session = isBlank(id) ? null : AgentExecutionStore.getInstance().findSessionById(id);
		return session != null && context.modelSecurity().canRead(session) ? session : null;
	}

	/**
	 * Whether a tool may send the given file: it is available, belongs to the conversation of the run,
	 * and the user of the run may read it.
	 */
	public static boolean isSendable(AgentFile file, ToolContext context) {
		AgentSession session = session(context);
		return file != null && session != null && context.modelSecurity().canRead(file) && !file.isExpired()
			&& file.getFile() != null && session.getFiles().contains(file);
	}

	/**
	 * A copy of the given file, so that what is sent stays what was shown, whatever happens to the file
	 * meanwhile.
	 *
	 * @param name
	 *        The name of the copy.
	 */
	public static BinaryData copy(AgentFile file, String name) {
		BinaryData data = file.getFile().toData();
		try (InputStream in = data.getStream()) {
			return BinaryDataFactory.createFileBasedBinaryData(in, data.getContentType(), name);
		} catch (IOException ex) {
			throw new IllegalStateException("The file '" + name + "' cannot be read.", ex);
		}
	}

	private static boolean isBlank(String text) {
		return text == null || text.isBlank();
	}

	/**
	 * Gives each of several files that are sent together a name of its own.
	 */
	public static final class UniqueNames {

		private final Set<String> _used = new HashSet<>();

		/**
		 * The given name, with a number before its extension if it is taken already.
		 */
		public String unique(String name) {
			String result = name;
			int dot = name.lastIndexOf('.');
			for (int n = 2; !_used.add(result); n++) {
				result = dot > 0 ? name.substring(0, dot) + "-" + n + name.substring(dot) : name + "-" + n;
			}
			return result;
		}

	}

}
