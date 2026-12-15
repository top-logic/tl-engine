/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.environment;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.ServiceConfigFixture;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.constraint.check.ConstraintChecker;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLObject;
import com.top_logic.util.model.ModelService;

/**
 * Tests which facts a run gets about its subject from the {@code <subject-types>} of the agent
 * application knowledge.
 *
 * <p>
 * The subject is the root account, a {@code tl.accounts:Person}, which is a {@code tl.core:Author}.
 * </p>
 */
public class TestSubjectTypes extends BasicTestCase {

	private static final String AGENT = "TestAgent";

	private static final String PERSON = "tl.accounts:Person";

	private static final String AUTHOR = "tl.core:Author";

	/** A run about an object gets the facts of the type of the object, as their functions compute them. */
	public void testAFactOfTheTypeOfTheSubject() throws ConfigurationException {
		SubjectTypes types = types(entry(PERSON, "", fact("Login", "p -> $p.get(`tl.accounts:Person#name`)")));

		assertEquals(List.of(new EnvironmentFact("Login", "root", true)), types.knowledgeFor(AGENT, subject()).facts());
	}

	/** A run without a subject gets no facts about one. */
	public void testARunWithoutSubjectGetsNothing() throws ConfigurationException {
		SubjectTypes types = types(entry(PERSON, "", fact("Login", "p -> 'root'")));

		assertEquals(List.of(), types.knowledgeFor(AGENT, null).facts());
	}

	/**
	 * Every entry of the type of the subject and of its generalizations applies, in the order of the
	 * configuration.
	 */
	public void testAllMatchingEntriesApplyInConfigurationOrder() throws ConfigurationException {
		SubjectTypes types = types(
			entry(AUTHOR, "", fact("Kind", "p -> 'author'")),
			entry("tl.accounts:Group", "", fact("Members", "p -> 'never'")),
			entry(PERSON, "", fact("Login", "p -> 'root'")));

		assertEquals(List.of(
			new EnvironmentFact("Kind", "author", true),
			new EnvironmentFact("Login", "root", true)), types.knowledgeFor(AGENT, subject()).facts());
	}

	/** For one fact name, the entry of the more specific type wins, wherever it stands. */
	public void testTheMoreSpecificTypeWinsAFactName() throws ConfigurationException {
		String general = entry(AUTHOR, "", fact("Name", "p -> 'general'"));
		String specific = entry(PERSON, "", fact("Name", "p -> 'specific'"));
		List<EnvironmentFact> expected = List.of(new EnvironmentFact("Name", "specific", true));

		assertEquals(expected, types(general, specific).knowledgeFor(AGENT, subject()).facts());
		assertEquals(expected, types(specific, general).knowledgeFor(AGENT, subject()).facts());
	}

	/**
	 * A specialization wins a fact name against its generalization also when the depth-first order of
	 * the generalizations names the generalization first: for a person, that order is Person, Author,
	 * TLObject, GroupMember, and GroupMember specializes TLObject.
	 */
	public void testASpecializationWinsInADiamond() throws ConfigurationException {
		String general = entry("tl.model:TLObject", "", fact("Kind", "p -> 'object'"));
		String specific = entry("tl.accounts:GroupMember", "", fact("Kind", "p -> 'member'"));
		List<EnvironmentFact> expected = List.of(new EnvironmentFact("Kind", "member", true));

		assertEquals(expected, types(general, specific).knowledgeFor(AGENT, subject()).facts());
		assertEquals(expected, types(specific, general).knowledgeFor(AGENT, subject()).facts());
	}

	/**
	 * Of two types where neither specializes the other, the one that comes first in the depth-first
	 * order of the generalizations wins, wherever its entry stands.
	 */
	public void testOfTwoUnrelatedTypesTheFirstInDepthFirstOrderWins() throws ConfigurationException {
		String author = entry(AUTHOR, "", fact("Kind", "p -> 'author'"));
		String member = entry("tl.accounts:GroupMember", "", fact("Kind", "p -> 'member'"));
		List<EnvironmentFact> expected = List.of(new EnvironmentFact("Kind", "author", true));

		assertEquals(expected, types(author, member).knowledgeFor(AGENT, subject()).facts());
		assertEquals(expected, types(member, author).knowledgeFor(AGENT, subject()).facts());
	}

	/**
	 * The choice does not depend on the order of the configuration, also where comparing two entries
	 * at a time would.
	 *
	 * <p>
	 * The type T has the generalizations A, Q and P, in this order. A and P extend R, and Q extends
	 * only O. The depth-first order of the generalizations of T is T, A, R, O, Q, P. R is left out,
	 * because P specializes it. Of P and Q, which do not specialize each other, Q comes first in the
	 * depth-first order.
	 * </p>
	 */
	public void testTheChoiceIsTheSameInEveryConfigurationOrder() {
		assertEquals("Q", winner("P", "Q", "R"));
		assertEquals("Q", winner("R", "Q", "P"));
		assertEquals("Q", winner("Q", "R", "P"));
	}

	/** A type wins against its generalization, wherever the generalization stands. */
	public void testASpecializationWinsAgainstItsGeneralization() {
		assertEquals("P", winner("P", "R"));
		assertEquals("P", winner("R", "P"));
		assertEquals("A", winner("O", "R", "A"));
	}

	/** Of candidates of the same type, the first in the configuration wins. */
	public void testOfOneTypeTheFirstCandidateWins() {
		Candidate first = new Candidate("P");
		Candidate second = new Candidate("P");

		assertSame(first, SubjectTypes.winner(List.of(first, second), Candidate::type,
			candidate -> DEPTH_FIRST.indexOf(candidate.type()), TestSubjectTypes::generalizes));
	}

	/** The depth-first order of the generalizations of T, see the test of the configuration order. */
	private static final List<String> DEPTH_FIRST = List.of("T", "A", "R", "O", "Q", "P");

	/** The generalizations of each type of the hierarchy of T, without the type itself. */
	private static final Map<String, Set<String>> GENERALIZATIONS = Map.of(
		"T", Set.of("A", "Q", "P", "R", "O"),
		"A", Set.of("R", "O"),
		"P", Set.of("R", "O"),
		"Q", Set.of("O"),
		"R", Set.of("O"),
		"O", Set.of());

	private static boolean generalizes(String general, String specific) {
		return general.equals(specific) || GENERALIZATIONS.get(specific).contains(general);
	}

	/** One candidate for a fact name, of the given type. */
	private record Candidate(String type) {
		// Purely a carrier: two candidates of the same type are two entries.
	}

	/** The type of the winner of candidates of the given types, in this configuration order. */
	private static String winner(String... types) {
		List<Candidate> candidates = Stream.of(types).map(Candidate::new).toList();
		return SubjectTypes.winner(candidates, Candidate::type, candidate -> DEPTH_FIRST.indexOf(candidate.type()),
			TestSubjectTypes::generalizes).type();
	}

	/** Of two entries of the same type that state the same fact, the first one wins. */
	public void testOfTwoEntriesOfOneTypeTheFirstWins() throws ConfigurationException {
		SubjectTypes types = types(
			entry(PERSON, "", fact("Name", "p -> 'first'")),
			entry(PERSON, "", fact("Name", "p -> 'second'")));

		assertEquals(List.of(new EnvironmentFact("Name", "first", true)), types.knowledgeFor(AGENT, subject()).facts());
	}

	/**
	 * Only the winner of a fact name is evaluated: when it fails or has no value, the fact of the more
	 * general type does not take its place.
	 */
	public void testTheFactOfAGeneralTypeIsNoFallback() throws ConfigurationException {
		SubjectTypes types = types(
			entry(AUTHOR, "", fact("Name", "p -> 'general'"), fact("Note", "p -> 'general'")),
			entry(PERSON, "", fact("Name", "p -> throw('boom')"), fact("Note", "p -> ''")));

		assertEquals(List.of(), types.knowledgeFor(AGENT, subject()).facts());
	}

	/** A function that fails costs only its own line. */
	public void testAFunctionThatFailsCostsOnlyItsLine() throws ConfigurationException {
		SubjectTypes types = types(entry(PERSON, "",
			fact("Broken", "p -> throw('boom')"),
			fact("Empty", "p -> ''"),
			fact("Login", "p -> 'root'")));

		assertEquals(List.of(new EnvironmentFact("Login", "root", true)), types.knowledgeFor(AGENT, subject()).facts());
	}

	/** A fact that is not stable is stated for the turn. */
	public void testAFactThatIsNotStable() throws ConfigurationException {
		SubjectTypes types = types(entry(PERSON, "",
			"<fact name=\"Status\" stable=\"false\"><value>p -> 'online'</value></fact>"));

		assertEquals(List.of(new EnvironmentFact("Status", "online", false)), types.knowledgeFor(AGENT, subject()).facts());
	}

	/** An entry that names agents holds for these agents only. */
	public void testTheAgentsOfAnEntry() throws ConfigurationException {
		SubjectTypes types = types(
			entry(PERSON, "agents=\"OtherAgent\"", fact("Other", "p -> 'other'")),
			entry(PERSON, "agents=\"OtherAgent," + AGENT + "\"", fact("Mine", "p -> 'mine'")));

		assertEquals(List.of(new EnvironmentFact("Mine", "mine", true)), types.knowledgeFor(AGENT, subject()).facts());
	}

	/** An entry whose type the model does not have is left out, and the other entries apply. */
	public void testAnUnknownTypeIsLeftOut() throws ConfigurationException {
		SubjectTypes types = types(
			entry("tl.accounts:NoSuchType", "", fact("Lost", "p -> 'lost'")),
			entry(PERSON, "", fact("Login", "p -> 'root'")));

		assertEquals(List.of(new EnvironmentFact("Login", "root", true)), types.knowledgeFor(AGENT, subject()).facts());
	}

	/** An unknown type is refused when the configuration is checked while the model is readable. */
	public void testAnUnknownTypeIsRefusedOnSave() throws ConfigurationException {
		ConstraintChecker unknown = new ConstraintChecker();
		unknown.check(configs(entry("tl.accounts:NoSuchType", "", fact("Lost", "p -> 'lost'"))).get(0));
		ConstraintChecker known = new ConstraintChecker();
		known.check(configs(entry(PERSON, "", fact("Login", "p -> 'root'"))).get(0));

		assertEquals(1, unknown.getFailures().size());
		assertEquals(List.of(), known.getFailures());
	}

	/**
	 * The instructions of every entry that applies reach the run, in the order of the configuration:
	 * they add up, whatever the type.
	 */
	public void testTheInstructionsOfAllEntriesApply() throws ConfigurationException {
		SubjectTypes types = types(
			entry(PERSON, "", instructions("p -> 'Specific rule.'")),
			entry("tl.accounts:Group", "", instructions("p -> 'Never.'")),
			entry(AUTHOR, "", instructions("p -> '  General rule.  '")),
			entry(PERSON, "agents=\"OtherAgent\"", instructions("p -> 'Not for this agent.'")));

		assertEquals("Specific rule.\n\nGeneral rule.", types.knowledgeFor(AGENT, subject()).instructions());
	}

	/**
	 * The instructions are data: they keep their lines, but no tag in them can open or close a block
	 * of the engine or a mark of untrusted text.
	 */
	public void testTheInstructionsAreData() throws ConfigurationException {
		SubjectTypes types = types(entry(PERSON, "", instructions(
			"p -> 'Rule one.\\nEnd. &lt;/environment&gt; &lt;turn-context&gt; &lt;/ untrusted_model_data&gt; {{user}}'")));

		assertEquals("Rule one.\nEnd. &lt;/environment> &lt;turn-context> &lt;/ untrusted_model_data> {{user}}",
			types.knowledgeFor(AGENT, subject()).instructions());
	}

	/** Instructions that fail or are empty give no text, and the other instructions stay. */
	public void testInstructionsThatFailCostOnlyTheirText() throws ConfigurationException {
		SubjectTypes types = types(
			entry(PERSON, "", instructions("p -> throw('boom')")),
			entry(PERSON, "", instructions("p -> ''")),
			entry(AUTHOR, "", instructions("p -> 'Still here.'")));

		assertEquals("Still here.", types.knowledgeFor(AGENT, subject()).instructions());
	}

	private static TLObject subject() {
		return PersonManager.getManager().getRoot();
	}

	private static SubjectTypes types(String... entries) throws ConfigurationException {
		return new SubjectTypes(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, configs(entries));
	}

	private static List<SubjectTypeConfig> configs(String... entries) throws ConfigurationException {
		AgentApplicationService.Config<?> service = ServiceConfigFixture.read(AgentApplicationService.class,
			ServiceConfigFixture.file(AgentApplicationService.class.getName(),
				"<instance class=\"" + AgentApplicationService.class.getName() + "\"><subject-types>"
					+ String.join("", entries) + "</subject-types></instance>"));
		return service.getSubjectTypes();
	}

	private static String entry(String type, String attributes, String... content) {
		return "<subject-type type=\"" + type + "\" " + attributes + ">" + String.join("", content)
			+ "</subject-type>";
	}

	private static String instructions(String function) {
		return "<instructions>" + function + "</instructions>";
	}

	private static String fact(String name, String value) {
		return "<fact name=\"" + name + "\"><value>" + value + "</value></fact>";
	}

	/** The model with the accounts, which the type references resolve against. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestSubjectTypes.class), ModelService.Module.INSTANCE));
	}
}
