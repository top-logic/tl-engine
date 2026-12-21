/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.environment;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import junit.framework.TestCase;

import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.UserMessage;

/**
 * Tests for {@link ConversationPrompt}: whose prompt is used, and which values a turn states.
 */
public class TestConversationPrompt extends TestCase {

	private static final String AGENT = "agent";

	private static final String ACCOUNT = "account-1";

	private static final Set<String> ALL = Set.copyOf(PromptPlaceholders.NAMES);

	private static final SituationValue MONDAY = date("2026-12-14");

	private static final SituationValue TUESDAY = date("2026-12-15");

	/** A value that does not change is never stated, and there is nothing to store. */
	public void testUnchangedValueIsNotStated() {
		ConversationPrompt prompt = prompt(ALL, MONDAY);

		assertSame(prompt, prompt.noting(List.of(MONDAY)));
		assertEquals(List.of(), prompt.toState(List.of(MONDAY)));
	}

	/** A value that changed is stated in every later turn, also when it is the original one again. */
	public void testReturnedValueIsStillStated() {
		ConversationPrompt changed = reread(prompt(ALL, MONDAY).noting(List.of(TUESDAY)));
		assertEquals(List.of(TUESDAY), changed.toState(List.of(TUESDAY)));

		assertSame(changed, changed.noting(List.of(MONDAY)));
		assertEquals(List.of(MONDAY), changed.toState(List.of(MONDAY)));
	}

	/** A value the prompt does not name is not stated, however it changes. */
	public void testValueThePromptDoesNotNameIsNotStated() {
		ConversationPrompt prompt = prompt(Set.of(PromptPlaceholders.USER), MONDAY);

		assertSame(prompt, prompt.noting(List.of(TUESDAY, fact("Project", "Airport"))));
	}

	/** A fact can change, appear and go; one that is gone is stated as empty. */
	public void testFacts() {
		ConversationPrompt prompt = prompt(ALL, fact("Project", "Airport"), fact("Tenant", "ACME"));
		List<SituationValue> now = List.of(fact("Project", "Harbour"), fact("Site", "North"));

		List<SituationValue> stated = reread(prompt.noting(now)).toState(now);
		assertEquals(List.of("Project", "Site", "Tenant"), stated.stream().map(SituationValue::label).toList());
		assertEquals(List.of(), stated.get(2).entries());
	}

	/**
	 * A memory the conversation wrote itself is no change, also if it takes the place of an older one
	 * below the limit; a memory that was deleted is one, and is not repeated.
	 */
	public void testMemories() {
		ConversationPrompt prompt = prompt(ALL, memories(entry("B", false), entry("A", false)));

		assertSame(prompt, prompt.noting(List.of(memories(entry("C", true), entry("B", false), entry("A", false)))));

		SituationValue deleted = memories(entry("C", true), entry("A", false));
		StringBuilder block = new StringBuilder();
		prompt.noting(List.of(deleted)).toState(List.of(deleted)).get(0).appendTo(block, "none");
		assertEquals("Known:\n- C\n- A\n", block.toString());
	}

	/** A capability that gets out of reach is stated, and so is that all are within reach again. */
	public void testCapabilities() {
		List<SituationValue> all = List.of(SituationValue.capabilities("Out of reach", List.of()));
		List<SituationValue> less = List.of(SituationValue.capabilities("Out of reach", List.of("models")));
		ConversationPrompt prompt = prompt(Set.of(SituationValue.CAPABILITIES), all.get(0));

		assertSame(prompt, prompt.noting(all));
		ConversationPrompt changed = reread(prompt.noting(less));
		assertEquals(less, changed.toState(less));
		assertEquals(all, changed.toState(all));
	}

	/** The prompt is the one of its agent and its account. */
	public void testBelongsTo() {
		ConversationPrompt prompt = reread(prompt(ALL, MONDAY));

		assertTrue(prompt.belongsTo(AGENT, ACCOUNT));
		assertFalse(prompt.belongsTo("other", ACCOUNT));
		assertFalse(prompt.belongsTo(AGENT, "account-2"));
		assertFalse(prompt.belongsTo(AGENT, ""));
		assertEquals("The prompt.", prompt.systemPrompt());
		assertEquals("The situation.", prompt.situation());
	}

	/** Nothing stored is no prompt; what cannot be read belongs to nobody. */
	public void testUnreadable() {
		assertNull(ConversationPrompt.read(null));
		assertNull(ConversationPrompt.read(""));
		for (String stored : List.of("{", "no json", "{}",
			prompt(ALL, MONDAY).toJson().replace("\"version\":1", "\"version\":99"))) {
			ConversationPrompt read = ConversationPrompt.read(stored);
			assertSame(stored, ConversationPrompt.UNREADABLE, read);
			assertFalse(read.belongsTo("", ""));
		}
	}

	/** Another agent of the same account goes on stating what earlier turns state. */
	public void testOtherAgentKeepsWhatWasStated() {
		ConversationPrompt previous = prompt(ALL, MONDAY).noting(List.of(TUESDAY));
		ConversationPrompt next =
			create("other", ACCOUNT, ALL, TUESDAY).replacing(previous, history("<turn-context>\nA\n</turn-context>"));

		assertEquals(List.of(TUESDAY), next.toState(List.of(TUESDAY)));
		assertEquals(Set.of(), next.withheldBlocks());
	}

	/**
	 * The blocks composed for another account are withheld, also after a further change of the account
	 * and after the stored value was lost.
	 */
	public void testOtherAccountWithholdsBlocks() {
		String first = "<turn-context>\nPreferences: mine\n</turn-context>";
		String second = "<turn-context>\nPreferences: yours\n</turn-context>";
		ConversationPrompt previous = prompt(ALL, MONDAY).noting(List.of(TUESDAY));
		ConversationPrompt next =
			reread(create(AGENT, "account-2", ALL, TUESDAY).replacing(previous, history(first)));

		assertEquals(List.of(), next.toState(List.of(TUESDAY)));
		List<Message> history = history(first);
		assertTrue(TurnContext.remove(history, next.withheldBlocks()));
		assertFalse(history.toString(), history.toString().contains("mine"));

		ConversationPrompt again = create(AGENT, ACCOUNT, ALL, TUESDAY).replacing(next, history(second));
		assertEquals(2, again.withheldBlocks().size());
		assertEquals(1, create(AGENT, ACCOUNT, ALL, TUESDAY)
			.replacing(ConversationPrompt.UNREADABLE, history(first)).withheldBlocks().size());
	}

	private static List<Message> history(String block) {
		List<Message> result =
			new ArrayList<>(List.of(new UserMessage("u", Instant.EPOCH, List.of(new TextContent("Question")))));
		TurnContext.place(result, block);
		return result;
	}

	private static ConversationPrompt prompt(Set<String> placeholders, SituationValue... values) {
		return create(AGENT, ACCOUNT, placeholders, values);
	}

	private static ConversationPrompt create(String agent, String account, Set<String> placeholders,
			SituationValue... values) {
		return ConversationPrompt.create(agent, account, "The prompt.", "The situation.", placeholders,
			List.of(values));
	}

	private static ConversationPrompt reread(ConversationPrompt prompt) {
		return ConversationPrompt.read(prompt.toJson());
	}

	private static SituationValue date(String value) {
		return SituationValue.of(PromptPlaceholders.DATE, "Date", value);
	}

	private static SituationValue fact(String name, String value) {
		return SituationValue.facts(List.of(new EnvironmentFact(name, value, true))).get(0);
	}

	private static SituationValue memories(SituationValue.Entry... entries) {
		return new SituationValue(PromptPlaceholders.MEMORIES, PromptPlaceholders.MEMORIES, "Known:",
			List.of(entries), true, 2);
	}

	private static SituationValue.Entry entry(String text, boolean own) {
		return new SituationValue.Entry("FACT:" + text, text, own);
	}
}
