/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.environment;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One value that the system prompt states about the situation of a run, as it is now.
 *
 * <p>
 * The system prompt of a conversation is composed once, see {@link ConversationPrompt}. A later run
 * compares its values with those the prompt states, and {@link TurnContext} states the ones that
 * differ.
 * </p>
 *
 * @param name
 *        Identifies the value within its prompt: the name of a {@link PromptPlaceholders placeholder},
 *        {@link #CAPABILITIES}, or {@link #FACT_PREFIX} and the name of a stable fact.
 * @param placeholder
 *        The placeholder a prompt states the value with; {@link #CAPABILITIES} for that value.
 * @param label
 *        What the value is called in front of the model, in the language of the account.
 * @param entries
 *        The value: one entry for a simple value, several for a list, none for an empty value.
 * @param list
 *        Whether the entries are stated as a list below the label.
 * @param limit
 *        How many entries a prompt states at most.
 */
record SituationValue(String name, String placeholder, String label, List<Entry> entries, boolean list, int limit) {

	/** The name of the value that lists the capabilities the run cannot reach. */
	static final String CAPABILITIES = "capabilities";

	/** Starts the name of a value that is a stable fact. */
	static final String FACT_PREFIX = PromptPlaceholders.CONTEXT + ":";

	/**
	 * One entry of a value.
	 *
	 * @param value
	 *        What is compared; the same in every language.
	 * @param text
	 *        What the model is told.
	 * @param own
	 *        Whether the conversation itself added the entry, so that the model knows it without being
	 *        told.
	 */
	record Entry(String value, String text, boolean own) {
		// Plain data.
	}

	/** A value that is one text; blank for an empty value. */
	static SituationValue of(String name, String label, String text) {
		return new SituationValue(name, name, label, entries(text == null ? List.of() : List.of(text)), false,
			Integer.MAX_VALUE);
	}

	/** The capabilities the run cannot reach. */
	static SituationValue capabilities(String label, Collection<String> names) {
		return of(CAPABILITIES, label, String.join(", ", names));
	}

	/** The stable facts, one value for each name. */
	static List<SituationValue> facts(List<EnvironmentFact> facts) {
		if (facts == null) {
			return List.of();
		}
		Map<String, List<String>> byName = new LinkedHashMap<>();
		for (EnvironmentFact fact : facts) {
			if (fact.stable()) {
				byName.computeIfAbsent(fact.name(), name -> new ArrayList<>()).add(fact.value());
			}
		}
		List<SituationValue> result = new ArrayList<>(byName.size());
		byName.forEach((name, texts) -> result.add(fact(name, texts)));
		return result;
	}

	/**
	 * The empty value with the given {@link #name()}, for a stable fact that the host states no more.
	 */
	static SituationValue gone(String name) {
		return fact(name.startsWith(FACT_PREFIX) ? name.substring(FACT_PREFIX.length()) : name, List.of());
	}

	private static SituationValue fact(String name, List<String> texts) {
		return new SituationValue(FACT_PREFIX + name, PromptPlaceholders.CONTEXT, name, entries(texts), false,
			Integer.MAX_VALUE);
	}

	private static List<Entry> entries(List<String> texts) {
		return texts.stream().filter(text -> !text.isBlank()).map(text -> new Entry(text, text, false)).toList();
	}

	/** What a prompt composed now states. */
	List<String> values() {
		return entries.stream().limit(limit).map(Entry::value).toList();
	}

	/**
	 * Whether the value is another one than the prompt of the conversation states.
	 *
	 * <p>
	 * An {@link Entry#own() own} entry that the prompt does not state is no difference.
	 * </p>
	 *
	 * @param stated
	 *        What the prompt states, the {@link #values()} of the run that composed it.
	 */
	boolean differsFrom(List<String> stated) {
		List<String> now = entries.stream()
			.filter(entry -> !entry.own() || stated.contains(entry.value()))
			.limit(limit)
			.map(Entry::value)
			.toList();
		return !now.equals(stated);
	}

	/**
	 * Appends the value as it is now to the per-turn block, each entry on one line.
	 *
	 * @param none
	 *        What to state for an empty value.
	 */
	void appendTo(StringBuilder block, String none) {
		// The label of a section is the heading it has in the environment block.
		String title = label.endsWith(":") ? label.substring(0, label.length() - 1) : label;
		if (entries.isEmpty()) {
			block.append(TurnContext.line(title, none));
			return;
		}
		if (list) {
			block.append(TurnContext.flatten(title)).append(":\n");
		}
		entries.stream().limit(limit).forEach(entry -> block.append(
			list ? "- " + TurnContext.flatten(entry.text()) + "\n" : TurnContext.line(title, entry.text())));
	}
}
