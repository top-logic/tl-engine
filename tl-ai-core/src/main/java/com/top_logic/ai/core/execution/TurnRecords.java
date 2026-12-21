/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.io.IOException;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonWriter;

import com.top_logic.ai.core.execution.model.Turn;
import com.top_logic.ai.core.session.persist.messages.PersistedPart;
import com.top_logic.ai.core.session.persist.messages.PersistedTurn;
import com.top_logic.ai.core.session.persist.messages.TokenUsageDto;

/**
 * The mapping between a {@link PersistedTurn} and the {@link Turn} object that records it.
 *
 * <p>
 * The values an evaluation filters by are attributes of the {@link Turn}: the ID, the number, the
 * start, the model and provider, the token counts, the question and the answer. Everything else of
 * the {@link PersistedTurn} - its parts, its sources, the composition of its context - is the JSON
 * of {@link Turn#getContent()}: a {@link PersistedTurn} without the values the attributes hold.
 * </p>
 *
 * <p>
 * The rating of a turn is no part of a {@link PersistedTurn}: it is written by the user, after the
 * run that wrote the turn, and writing the turn again leaves it alone.
 * </p>
 */
final class TurnRecords {

	/** Separates the texts of several parts in {@link Turn#getQuestion()} and {@link Turn#getAnswer()}. */
	private static final String PART_SEPARATOR = "\n\n";

	private TurnRecords() {
		// Static helpers.
	}

	/**
	 * Makes the given {@link Turn} record the given {@link PersistedTurn}.
	 *
	 * <p>
	 * Must run in a transaction. Writes only the values that differ, so that writing a turn that has
	 * not changed since its last write changes nothing.
	 * </p>
	 *
	 * @return Whether a value was written.
	 */
	static boolean apply(Turn row, PersistedTurn turn) {
		boolean changed = false;
		if (!Objects.equals(row.getTurnId(), turn.getId())) {
			row.setTurnId(turn.getId());
			changed = true;
		}
		Integer number = Integer.valueOf(turn.getTurnNumber());
		if (!number.equals(row.getTurnNumber())) {
			row.setTurnNumber(number);
			changed = true;
		}
		Date startedAt = turn.getTimestamp() == 0 ? null : new Date(turn.getTimestamp());
		if (!Objects.equals(row.getStartedAt(), startedAt)) {
			row.setStartedAt(startedAt);
			changed = true;
		}
		String model = emptyToNull(turn.getModel());
		if (!Objects.equals(row.getModel(), model)) {
			row.setModel(model);
			changed = true;
		}
		String provider = emptyToNull(turn.getProvider());
		if (!Objects.equals(row.getProvider(), provider)) {
			row.setProvider(provider);
			changed = true;
		}
		TokenUsageDto usage = turn.getUsage();
		changed |= setTokens(row.getInputTokens(), usage == null ? null : usage.getInputTokens(), row::setInputTokens);
		changed |= setTokens(row.getOutputTokens(), usage == null ? null : usage.getOutputTokens(), row::setOutputTokens);
		changed |= setTokens(row.getThinkingTokens(), usage == null ? null : usage.getThinkingTokens(),
			row::setThinkingTokens);
		changed |= setTokens(row.getCacheReadTokens(), usage == null ? null : usage.getCacheReadTokens(),
			row::setCacheReadTokens);
		changed |= setTokens(row.getCacheWriteTokens(), usage == null ? null : usage.getCacheWriteTokens(),
			row::setCacheWriteTokens);
		String question = text(turn.getUserParts());
		if (!Objects.equals(row.getQuestion(), question)) {
			row.setQuestion(question);
			changed = true;
		}
		String answer = text(turn.getAssistantParts());
		if (!Objects.equals(row.getAnswer(), answer)) {
			row.setAnswer(answer);
			changed = true;
		}
		String content = content(turn);
		if (!Objects.equals(row.getContent(), content)) {
			row.setContent(content);
			changed = true;
		}
		return changed;
	}

	/**
	 * The {@link PersistedTurn} the given {@link Turn} records.
	 *
	 * @throws IOException
	 *         When {@link Turn#getContent()} cannot be read.
	 */
	static PersistedTurn read(Turn row) throws IOException {
		String content = row.getContent();
		PersistedTurn turn = content == null || content.isEmpty()
			? PersistedTurn.create()
			: PersistedTurn.readPersistedTurn(new JsonReader(new StringR(content)));
		turn.setId(nullToEmpty(row.getTurnId()));
		Integer number = row.getTurnNumber();
		turn.setTurnNumber(number == null ? 0 : number.intValue());
		Date startedAt = row.getStartedAt();
		turn.setTimestamp(startedAt == null ? 0 : startedAt.getTime());
		turn.setModel(nullToEmpty(row.getModel()));
		turn.setProvider(nullToEmpty(row.getProvider()));
		if (row.getInputTokens() != null || row.getOutputTokens() != null || row.getThinkingTokens() != null
			|| row.getCacheReadTokens() != null || row.getCacheWriteTokens() != null) {
			turn.setUsage(TokenUsageDto.create()
				.setInputTokens(intValue(row.getInputTokens()))
				.setOutputTokens(intValue(row.getOutputTokens()))
				.setThinkingTokens(intValue(row.getThinkingTokens()))
				.setCacheReadTokens(intValue(row.getCacheReadTokens()))
				.setCacheWriteTokens(intValue(row.getCacheWriteTokens())));
		}
		return turn;
	}

	/**
	 * The JSON of {@link Turn#getContent()}: the given turn without the values the attributes of
	 * the {@link Turn} hold.
	 */
	static String content(PersistedTurn turn) {
		PersistedTurn parts;
		try {
			parts = PersistedTurn.readPersistedTurn(new JsonReader(new StringR(toJson(turn))));
		} catch (IOException ex) {
			throw new IllegalStateException("Cannot copy turn " + turn.getId() + ".", ex);
		}
		parts.setId("");
		parts.setTurnNumber(0);
		parts.setTimestamp(0);
		parts.setModel("");
		parts.setProvider("");
		parts.setUsage(null);
		// Rendered when a turn is read for display, never stored.
		parts.setContentHtml("");
		return toJson(parts);
	}

	private static String toJson(PersistedTurn turn) {
		StringW buffer = new StringW();
		try (JsonWriter json = new JsonWriter(buffer)) {
			turn.writeTo(json);
		} catch (IOException ex) {
			throw new IllegalStateException("Cannot serialize turn " + turn.getId() + ".", ex);
		}
		return buffer.toString();
	}

	/** The texts of the given parts, <code>null</code> when they hold none. */
	private static String text(List<PersistedPart> parts) {
		StringBuilder result = new StringBuilder();
		for (PersistedPart part : parts) {
			if (!part.hasTextData()) {
				continue;
			}
			String text = part.getTextData().getText();
			if (text == null || text.isBlank()) {
				continue;
			}
			if (result.length() > 0) {
				result.append(PART_SEPARATOR);
			}
			result.append(text);
		}
		return result.length() == 0 ? null : result.toString();
	}

	private static boolean setTokens(Long stored, Integer value, Consumer<Long> setter) {
		Long newValue = value == null ? null : Long.valueOf(value.longValue());
		if (Objects.equals(stored, newValue)) {
			return false;
		}
		setter.accept(newValue);
		return true;
	}

	private static int intValue(Long value) {
		return value == null ? 0 : value.intValue();
	}

	private static String emptyToNull(String value) {
		return value == null || value.isEmpty() ? null : value;
	}

	private static String nullToEmpty(String value) {
		return value == null ? "" : value;
	}
}
