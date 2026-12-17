/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.environment;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import com.top_logic.basic.Logger;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.MemoryKind;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.UserMemory;

/**
 * What the agent already knows about the account a run acts for.
 *
 * <p>
 * The newest memories of that account are rendered into the environment block, so an agent opens
 * every conversation knowing what the user told it in the ones before. What does not fit the cap is
 * still stored and still findable with the {@code recall} tool.
 * </p>
 *
 * <h2>Memories of the running conversation</h2>
 *
 * <p>
 * The block is part of the system prompt, which stays the same for a whole conversation, see
 * {@link ConversationPrompt}. A memory the agent writes in turn 3 is therefore not in the block of
 * turn 4, and the turn does not state it either: the agent wrote it itself. It is in the prompt of the
 * next conversation. Any other change of the list, e.g. a memory the user deleted, is stated in the
 * {@link TurnContext} of the next turn.
 * </p>
 *
 * @see UserMemorySettings
 */
public class UserMemories {

	/**
	 * One memory, reduced to what the model is told about it.
	 *
	 * <p>
	 * Not the {@link UserMemory} wrapper: the list is read once for a run and independent of the
	 * revision of the database it was read in.
	 * </p>
	 *
	 * @param kind
	 *        What kind of thing is kept; may be {@code null} for a row that carries none.
	 * @param text
	 *        What is kept; never {@code null}.
	 * @param own
	 *        Whether the memory was written in the conversation the entry was read for.
	 */
	public record Entry(MemoryKind kind, String text, boolean own) {

		/** A memory that was not written in the running conversation. */
		public Entry(MemoryKind kind, String text) {
			this(kind, text, false);
		}

		/** An {@link Entry} for the given row, or {@code null} when the row has no text. */
		static Entry of(UserMemory memory, AgentSession conversation) {
			String text = memory == null ? null : memory.getText();
			if (text == null || text.isBlank()) {
				return null;
			}
			return new Entry(AgentExecutionStore.memoryKindOf(memory), text.strip(),
				conversation != null && conversation.equals(memory.getSession()));
		}
	}

	private UserMemories() {
		// Static utility.
	}

	/**
	 * The memories of the given account, newest first.
	 *
	 * <p>
	 * Answers with an empty list rather than failing when the store is not running or the model has
	 * no such type yet: the block is prompt text, and no run should fail because it could not be
	 * looked up.
	 * </p>
	 *
	 * @param account
	 *        The account the run acts for; {@code null} yields an empty list.
	 * @param conversation
	 *        The conversation the run belongs to, see {@link Entry#own()}; may be <code>null</code>.
	 */
	public static List<Entry> load(Person account, AgentSession conversation) {
		if (account == null || !UserMemorySettings.enabled()
				|| !AgentExecutionStore.Module.INSTANCE.isActive()) {
			return List.of();
		}
		try {
			List<UserMemory> rows = AgentExecutionStore.getInstance().memoriesOf(account, 0);
			List<Entry> entries = new ArrayList<>(rows.size());
			for (UserMemory row : rows) {
				Entry entry = Entry.of(row, conversation);
				if (entry != null) {
					entries.add(entry);
				}
			}
			return List.copyOf(entries);
		} catch (RuntimeException ex) {
			Logger.debug("Failed to read the acting account's memories; "
				+ "the environment block carries none.", ex, UserMemories.class);
			return List.of();
		}
	}

	/** The memories the block states: the newest ones, at most {@link UserMemorySettings#maxLoaded()}. */
	static List<Entry> capped(List<Entry> entries, int limit) {
		return limit > 0 && entries.size() > limit ? entries.subList(0, limit) : entries;
	}

	/**
	 * The memories as a value to compare with those the prompt of the conversation states.
	 *
	 * @param entries
	 *        All memories of the account, newest first.
	 * @param limit
	 *        How many of them the block states.
	 * @param heading
	 *        The section heading, already in the account's language.
	 * @param label
	 *        Resolves a kind to its label in the account's language.
	 */
	static SituationValue situation(List<Entry> entries, int limit, String heading,
			Function<MemoryKind, String> label) {
		List<SituationValue.Entry> values = entries.stream()
			.map(entry -> new SituationValue.Entry(
				(entry.kind() == null ? "" : entry.kind().name()) + ":" + entry.text(),
				line(entry, label), entry.own()))
			.filter(entry -> !entry.text().isEmpty())
			.toList();
		return new SituationValue(PromptPlaceholders.MEMORIES, PromptPlaceholders.MEMORIES, heading, values, true,
			limit > 0 ? limit : Integer.MAX_VALUE);
	}

	/**
	 * The {@code {{memories}}} section: the heading and one line per memory, or nothing when there
	 * is none.
	 *
	 * <p>
	 * Each line names its kind, because the three are acted on differently: a preference is
	 * honoured, a fact is used, a piece of feedback is a correction to apply again. A text is put on
	 * one line - the block is read line by line, and a second line would read as a memory of its
	 * own - and cannot write a tag of the block.
	 * </p>
	 *
	 * @param entries
	 *        What to render; {@code null} or empty yields the empty string.
	 * @param heading
	 *        The section heading, already in the account's language.
	 * @param label
	 *        Resolves a kind to its label in the account's language.
	 */
	static String section(List<Entry> entries, String heading, Function<MemoryKind, String> label) {
		if (entries == null || entries.isEmpty()) {
			return "";
		}
		List<String> lines = new ArrayList<>(entries.size());
		for (Entry entry : entries) {
			String line = line(entry, label);
			if (!line.isEmpty()) {
				lines.add("- " + line);
			}
		}
		if (lines.isEmpty()) {
			return "";
		}
		return heading + "\n" + String.join("\n", lines);
	}

	/** The memory with its kind, as it is listed; empty for a memory without text. */
	private static String line(Entry entry, Function<MemoryKind, String> label) {
		String text = oneLine(entry.text());
		if (text.isEmpty()) {
			return "";
		}
		String kind = entry.kind() == null ? null : label.apply(entry.kind());
		return (kind == null || kind.isBlank() ? "" : "[" + kind + "] ") + text;
	}

	/**
	 * One memory as exactly one line of the block.
	 *
	 * <p>
	 * The text goes through {@link TurnContext#flatten(String)} first, like a fact value: a memory is
	 * a value in the same block, and a line terminator or a block tag in it must not add a line to
	 * the block or close it. Every run of white space is then collapsed.
	 * </p>
	 */
	private static String oneLine(String text) {
		return TurnContext.flatten(text).replaceAll("\\s+", " ").strip();
	}

	/** The resource key naming the given kind to the model. */
	static ResKey labelKey(MemoryKind kind) {
		return switch (kind) {
			case PREFERENCE -> I18NConstants.MEMORY_KIND_PREFERENCE;
			case FACT -> I18NConstants.MEMORY_KIND_FACT;
			case FEEDBACK -> I18NConstants.MEMORY_KIND_FEEDBACK;
		};
	}
}
