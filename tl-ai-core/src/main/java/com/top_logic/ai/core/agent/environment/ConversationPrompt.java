/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.environment;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonWriter;
import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.io.StringW;

import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.session.persist.messages.ConversationPromptDto;
import com.top_logic.ai.core.session.persist.messages.PromptValueDto;
import com.top_logic.basic.Logger;

/**
 * The system prompt of a conversation.
 *
 * <p>
 * Composed with the first run of the conversation and sent by every later one, so that the requests
 * of a conversation all start with the same bytes: the prompt caches of the providers depend on it,
 * and so do the signatures of Claude's thinking. Stored at
 * {@link com.top_logic.ai.core.execution.model.AgentSession#getConversationPrompt()}. What the
 * situation of a later run has different from what the prompt states is stated by the
 * {@link TurnContext} of the turn.
 * </p>
 *
 * <p>
 * The prompt belongs to one agent and one account. It holds the preferences and the memories of the
 * account and was composed with its rights, so a run of another agent or another account composes a
 * prompt of its own, see {@link #belongsTo(String, String)}. The turns of the conversation can hold
 * {@link TurnContext} blocks that were composed for another account; a run leaves them out, see
 * {@link #withheldBlocks()}.
 * </p>
 *
 * <p>
 * Immutable.
 * </p>
 */
public final class ConversationPrompt {

	/**
	 * Version of the stored format. A prompt stored with another version is not used.
	 */
	static final int VERSION = 1;

	/** A stored prompt that cannot be read. Belongs to no agent and no account. */
	public static final ConversationPrompt UNREADABLE = new ConversationPrompt(ConversationPromptDto.create());

	private final ConversationPromptDto _data;

	private ConversationPrompt(ConversationPromptDto data) {
		_data = data;
	}

	/**
	 * Composes the prompt of a conversation.
	 *
	 * @param agent
	 *        The name of the agent.
	 * @param account
	 *        The ID of the account the run acts for; empty for none.
	 * @param systemPrompt
	 *        The text to send.
	 * @param situation
	 *        The part of the text that states the situation.
	 * @param placeholders
	 *        The names of the placeholders the text was composed with.
	 * @param values
	 *        The values the text was composed from.
	 */
	static ConversationPrompt create(String agent, String account, String systemPrompt, String situation,
			Collection<String> placeholders, List<SituationValue> values) {
		ConversationPromptDto data = ConversationPromptDto.create()
			.setVersion(VERSION)
			.setAgent(agent)
			.setAccount(account)
			.setSystemPrompt(systemPrompt)
			.setSituation(situation)
			.setPlaceholders(List.copyOf(placeholders));
		for (SituationValue value : values) {
			List<String> stated = value.values();
			if (!stated.isEmpty()) {
				data.addValue(PromptValueDto.create().setName(value.name()).setEntries(stated));
			}
		}
		return new ConversationPrompt(data);
	}

	/**
	 * Reads a stored prompt.
	 *
	 * @param json
	 *        The stored value; may be <code>null</code>.
	 * @return The prompt; <code>null</code> if none is stored, {@link #UNREADABLE} for a value of
	 *         another {@link #VERSION} or one that cannot be parsed.
	 */
	public static ConversationPrompt read(String json) {
		if (json == null || json.isBlank()) {
			return null;
		}
		try {
			ConversationPromptDto data =
				ConversationPromptDto.readConversationPromptDto(new JsonReader(new StringR(json)));
			return data.getVersion() == VERSION ? new ConversationPrompt(data) : UNREADABLE;
		} catch (IOException | RuntimeException ex) {
			// The message of the parser can quote the value, which holds personal data.
			Logger.warn("The stored system prompt of a conversation cannot be read (" + ex.getClass().getName()
				+ "); it is composed anew.", ConversationPrompt.class);
			return UNREADABLE;
		}
	}

	/** The value to store. */
	public String toJson() {
		StringW buffer = new StringW();
		try (JsonWriter json = new JsonWriter(buffer)) {
			_data.writeTo(json);
		} catch (IOException ex) {
			throw new IllegalStateException("Cannot serialize the system prompt of a conversation.", ex);
		}
		return buffer.toString();
	}

	/** The text every run of the conversation sends. */
	public String systemPrompt() {
		return _data.getSystemPrompt();
	}

	/** The part of {@link #systemPrompt()} that states the situation. */
	public String situation() {
		return _data.getSituation();
	}

	/**
	 * Whether a run of the given agent for the given account sends this prompt.
	 *
	 * @param account
	 *        The ID of the account; empty for none.
	 */
	boolean belongsTo(String agent, String account) {
		return servesAccount(account) && Objects.equals(_data.getAgent(), agent);
	}

	private boolean servesAccount(String account) {
		return _data.getVersion() == VERSION && _data.getAccount().equals(account);
	}

	/**
	 * This prompt, taking the place of the one the conversation had.
	 *
	 * <p>
	 * The earlier turns stay in the history, with their {@link TurnContext} blocks. If the blocks
	 * were composed for the same account, what they state stays stated, because the newest block is
	 * the one that holds. The blocks of another account are withheld.
	 * </p>
	 *
	 * @param previous
	 *        The prompt the conversation had; <code>null</code> for none.
	 * @param history
	 *        The messages of the conversation.
	 */
	ConversationPrompt replacing(ConversationPrompt previous, List<Message> history) {
		if (previous == null) {
			return this;
		}
		Set<String> withheld = new LinkedHashSet<>(previous._data.getWithheldBlocks());
		boolean sameAccount = previous.servesAccount(_data.getAccount());
		if (!sameAccount) {
			withheld.addAll(TurnContext.digests(history));
		}
		ConversationPromptDto data = copy();
		data.setWithheldBlocks(List.copyOf(withheld));
		data.setChanged(sameAccount ? List.copyOf(previous._data.getChanged()) : List.of());
		return new ConversationPrompt(data);
	}

	/**
	 * The {@link TurnContext#digests(List) digests} of the blocks in the history that a run of this
	 * account must not send.
	 */
	public Set<String> withheldBlocks() {
		return Set.copyOf(_data.getWithheldBlocks());
	}

	/**
	 * This prompt, remembering which of the given values differ from what it states.
	 *
	 * @param situation
	 *        The values of the current run.
	 * @return This object if there is nothing to add.
	 */
	ConversationPrompt noting(List<SituationValue> situation) {
		Set<String> changed = new LinkedHashSet<>(_data.getChanged());
		Set<String> present = new LinkedHashSet<>();
		for (SituationValue value : situation) {
			present.add(value.name());
			if (_data.getPlaceholders().contains(value.placeholder()) && value.differsFrom(stated(value.name()))) {
				changed.add(value.name());
			}
		}
		for (PromptValueDto value : _data.getValues()) {
			if (value.getName().startsWith(SituationValue.FACT_PREFIX) && !present.contains(value.getName())
				&& _data.getPlaceholders().contains(PromptPlaceholders.CONTEXT)) {
				changed.add(value.getName());
			}
		}
		if (changed.size() == _data.getChanged().size()) {
			return this;
		}
		return new ConversationPrompt(copy().setChanged(List.copyOf(changed)));
	}

	/**
	 * What the turn of the current run has to state: every value that has differed from the prompt
	 * in this or an earlier run.
	 *
	 * @param situation
	 *        The values of the current run.
	 */
	List<SituationValue> toState(List<SituationValue> situation) {
		List<SituationValue> result = new ArrayList<>();
		Set<String> missing = new LinkedHashSet<>(_data.getChanged());
		for (SituationValue value : situation) {
			if (missing.remove(value.name())) {
				result.add(value);
			}
		}
		for (String name : missing) {
			result.add(SituationValue.gone(name));
		}
		return result;
	}

	private List<String> stated(String name) {
		for (PromptValueDto value : _data.getValues()) {
			if (value.getName().equals(name)) {
				return value.getEntries();
			}
		}
		return List.of();
	}

	private ConversationPromptDto copy() {
		return ConversationPromptDto.create()
			.setVersion(_data.getVersion())
			.setAgent(_data.getAgent())
			.setAccount(_data.getAccount())
			.setSystemPrompt(_data.getSystemPrompt())
			.setSituation(_data.getSituation())
			.setPlaceholders(_data.getPlaceholders())
			.setValues(_data.getValues())
			.setChanged(_data.getChanged())
			.setWithheldBlocks(_data.getWithheldBlocks());
	}
}
