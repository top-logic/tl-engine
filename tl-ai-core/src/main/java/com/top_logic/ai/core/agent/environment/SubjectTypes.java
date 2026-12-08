/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.environment;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.ToIntFunction;

import com.top_logic.ai.tool.api.UntrustedEnvelope;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLType;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.ai.core.agent.AgentFilter;

/**
 * The {@link SubjectTypeConfig entries} of the agent application knowledge, ready to tell a run what
 * the application states about its subject.
 *
 * <p>
 * Built when the service starts, but no type is resolved then: the service starts before the model
 * is readable. The type of an entry is resolved for each run, so that a change of the model needs no
 * restart. A TL-Script function of an entry is compiled when the model is readable, at its first
 * use, if the service starts before the model.
 * </p>
 *
 * <h2>Several entries for one object</h2>
 *
 * <p>
 * Every entry whose type is the type of the subject or one of its generalizations applies, in the
 * order of the configuration: knowledge adds up. When several entries state a fact of the same name,
 * one of them wins, in two steps: first each entry is left out whose type is a generalization of the
 * type of another of these entries. Of the rest, the entry whose type comes first in the depth-first
 * order of the generalizations of the subject's type wins, and of entries of the same type the first
 * one. Only the winner is evaluated: when it fails or has no value, the run gets no line of that
 * name, not the fact of the more general type.
 * </p>
 *
 * <p>
 * The instructions add up without such a rule: each entry that applies gives its text, in the order
 * of the configuration.
 * </p>
 *
 * <h2>The instructions are data</h2>
 *
 * <p>
 * The text of the instructions is often computed from attributes that the users of the application
 * write. It stays a rule that the model follows, but it cannot look like a statement of the engine
 * itself: the start of each tag of the environment block, of the per-turn block and of the marks of
 * untrusted text is made harmless, the way it is in a fact value and in a tool result. And no
 * placeholder in it is filled, so a {@code {{user}}} in an attribute stays as it is.
 * </p>
 */
public final class SubjectTypes {

	/** No entries: a run learns nothing about its subject. */
	public static final SubjectTypes NONE = new SubjectTypes(List.<Entry> of());

	private final List<Entry> _entries;

	/**
	 * Creates {@link SubjectTypes} from their configuration.
	 *
	 * @param context
	 *        The context instantiating the functions of the entries.
	 * @param configs
	 *        The configured entries.
	 */
	public SubjectTypes(InstantiationContext context, List<? extends SubjectTypeConfig> configs) {
		this(entries(context, configs));
	}

	private SubjectTypes(List<Entry> entries) {
		_entries = List.copyOf(entries);
	}

	private static List<Entry> entries(InstantiationContext context, List<? extends SubjectTypeConfig> configs) {
		List<Entry> entries = new ArrayList<>(configs.size());
		for (SubjectTypeConfig config : configs) {
			entries.add(new Entry(context, config));
		}
		return entries;
	}

	/**
	 * What the application states about the given subject for a run of the given agent.
	 *
	 * @param agentName
	 *        The technical name of the agent of the run.
	 * @param subject
	 *        The checked subject of the run, or <code>null</code> for none.
	 * @return The facts and the instructions about the subject; {@link Knowledge#NONE} for a run
	 *         without a subject.
	 */
	public Knowledge knowledgeFor(String agentName, TLObject subject) {
		List<Match> matches = matches(agentName, subject);
		if (matches.isEmpty()) {
			return Knowledge.NONE;
		}
		return new Knowledge(facts(matches, subject), instructions(matches, subject));
	}

	private static List<EnvironmentFact> facts(List<Match> matches, TLObject subject) {
		Map<String, List<Match>> candidates = new HashMap<>();
		for (Match match : matches) {
			for (AgentFact fact : match.entry().facts()) {
				candidates.computeIfAbsent(fact.name(), name -> new ArrayList<>()).add(match);
			}
		}
		Map<String, Match> winners = new HashMap<>();
		candidates.forEach((name, list) -> winners.put(name,
			winner(list, Match::type, Match::distance, TLModelUtil::isGeneralization)));
		List<EnvironmentFact> result = new ArrayList<>();
		for (Match match : matches) {
			for (AgentFact fact : match.entry().facts()) {
				if (winners.get(fact.name()) != match) {
					continue;
				}
				EnvironmentFact value = fact.evaluate(subject);
				if (value != null) {
					result.add(value);
				}
			}
		}
		return result;
	}

	private static String instructions(List<Match> matches, TLObject subject) {
		List<String> texts = new ArrayList<>();
		for (Match match : matches) {
			AgentFact instructions = match.entry().instructions();
			if (instructions == null) {
				continue;
			}
			EnvironmentFact text = instructions.evaluate(subject);
			if (text != null) {
				texts.add(asData(text.value().strip()));
			}
		}
		return String.join("\n\n", texts);
	}

	/**
	 * The text with every tag of a block of the engine made harmless, its lines kept.
	 */
	static String asData(String text) {
		return UntrustedEnvelope.neutralizeEnvelopeTags(TurnContext.escapeBlockTags(text));
	}

	/**
	 * What the application states about the subject of one run.
	 *
	 * @param facts
	 *        The facts about the subject, in the order of the configuration.
	 * @param instructions
	 *        The rule text of all entries that apply, separated by a blank line, as data; the empty
	 *        string for none.
	 */
	public record Knowledge(List<EnvironmentFact> facts, String instructions) {

		/** Nothing about the subject. */
		public static final Knowledge NONE = new Knowledge(List.of(), "");
	}

	/**
	 * The entries that apply to a run of the given agent about the given subject, in the order of
	 * the configuration.
	 */
	private List<Match> matches(String agentName, TLObject subject) {
		if (subject == null || _entries.isEmpty() || !(subject.tType() instanceof TLClass type)) {
			return List.of();
		}
		// Depth-first from the type itself: the second step of the choice of a fact, see winner.
		List<TLClass> depthFirst = List.copyOf(TLModelUtil.getReflexiveTransitiveGeneralizations(type));
		List<Match> result = new ArrayList<>();
		for (Entry entry : _entries) {
			if (!AgentFilter.appliesTo(entry.agents(), agentName)) {
				continue;
			}
			TLClass entryType = entry.type();
			if (entryType == null) {
				continue;
			}
			int distance = depthFirst.indexOf(entryType);
			if (distance >= 0) {
				result.add(new Match(entry, entryType, distance));
			}
		}
		return result;
	}

	/**
	 * Of the candidates for one fact name, the one whose fact the run gets.
	 *
	 * <p>
	 * Two steps, so that the choice does not depend on the order of the configuration: first each
	 * candidate is dropped whose type is a generalization of the type of another candidate. Of the
	 * rest, the candidate whose type comes first in the depth-first order of the generalizations of
	 * the subject's type wins, and of candidates of the same type the first one. The depth-first order
	 * alone is not enough: with several generalizations, a general type can come before one of its own
	 * specializations.
	 * </p>
	 *
	 * @param candidates
	 *        The candidates in the order of the configuration; not empty.
	 * @param typeOf
	 *        The type of a candidate.
	 * @param position
	 *        The position of the type of a candidate in the depth-first order.
	 * @param generalizes
	 *        Whether the first type is a generalization of the second.
	 */
	static <C, T> C winner(List<C> candidates, Function<C, T> typeOf, ToIntFunction<C> position,
			BiPredicate<T, T> generalizes) {
		C result = null;
		for (C candidate : candidates) {
			if (generalizesAnother(candidate, candidates, typeOf, generalizes)) {
				continue;
			}
			if (result == null || position.applyAsInt(candidate) < position.applyAsInt(result)) {
				result = candidate;
			}
		}
		return result;
	}

	private static <C, T> boolean generalizesAnother(C candidate, List<C> candidates, Function<C, T> typeOf,
			BiPredicate<T, T> generalizes) {
		T type = typeOf.apply(candidate);
		for (C other : candidates) {
			T otherType = typeOf.apply(other);
			if (!type.equals(otherType) && generalizes.test(type, otherType)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The class the given reference names, or <code>null</code> when the model has no such class.
	 */
	static TLClass resolve(TLModelPartRef ref) {
		try {
			TLType type = ref.resolveType();
			return type instanceof TLClass clazz ? clazz : null;
		} catch (RuntimeException ex) {
			return null;
		}
	}

	/**
	 * An entry that applies to a subject.
	 *
	 * @param type
	 *        The type of the entry.
	 * @param distance
	 *        The position of the type of the entry in the depth-first order of the generalizations of
	 *        the subject's type; {@code 0} for the type itself.
	 */
	private record Match(Entry entry, TLClass type, int distance) {
		// Purely a carrier.
	}

	/**
	 * One configured entry with its instantiated functions.
	 */
	private static final class Entry {

		private final TLModelPartRef _type;

		private final List<String> _agents;

		private final List<AgentFact> _facts;

		private final AgentFact _instructions;

		private final AtomicBoolean _reportedUnknown = new AtomicBoolean();

		Entry(InstantiationContext context, SubjectTypeConfig config) {
			_type = config.getType();
			_agents = List.copyOf(config.getAgents());
			List<AgentFact> facts = new ArrayList<>();
			for (SubjectTypeConfig.Fact fact : config.getFacts()) {
				SubjectTypeConfig.Fact.Value value = context.getInstance(fact.getValue());
				if (value == null) {
					// Reported to the context.
					continue;
				}
				facts.add(new AgentFact(fact.getName(), fact.getStable(),
					arguments -> value.value((TLObject) arguments[0])));
			}
			_facts = List.copyOf(facts);
			// Evaluated as a fact is: one evaluation and one failure rule for every function of the
			// subject.
			SubjectTypeConfig.Instructions instructions = context.getInstance(config.getInstructions());
			_instructions = instructions == null ? null
				: new AgentFact("Instructions for " + _type.qualifiedName(), true,
					arguments -> instructions.instructions((TLObject) arguments[0]));
		}

		List<String> agents() {
			return _agents;
		}

		List<AgentFact> facts() {
			return _facts;
		}

		/** The function of the instructions, evaluated as a fact is, or <code>null</code> for none. */
		AgentFact instructions() {
			return _instructions;
		}

		/**
		 * The type of the entry, or <code>null</code> with one log line for an entry whose type the
		 * model does not have.
		 */
		TLClass type() {
			TLClass result = resolve(_type);
			if (result == null && !_reportedUnknown.getAndSet(true)) {
				Logger.warn("The subject type '" + _type.qualifiedName() + "' of the agent application"
					+ " knowledge is no class of the model. Its entry is left out of every run.",
					SubjectTypes.class);
			}
			return result;
		}
	}
}
