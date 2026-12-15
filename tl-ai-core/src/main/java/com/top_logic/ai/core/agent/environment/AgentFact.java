/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.environment;

import com.top_logic.basic.Logger;
import com.top_logic.layout.provider.MetaLabelProvider;

/**
 * A fact computed when a run starts.
 *
 * <p>
 * The one evaluation of every fact an application states: the facts of an agent definition (no
 * arguments), the facts of a chat page (the page inputs as arguments) and the facts of a subject
 * type (the subject as argument). So the rule for a fact without a value is the same at all places:
 * see {@link #evaluate(Object...)}.
 * </p>
 *
 * @see EnvironmentFact
 */
public final class AgentFact {

	/**
	 * The computation of the value of an {@link AgentFact} from the arguments of its evaluation.
	 */
	public interface Computation {

		/**
		 * Computes the value of the fact.
		 *
		 * @param arguments
		 *        The arguments the fact is {@link AgentFact#evaluate(Object...) evaluated} with.
		 * @return The value: a string, or an object whose label is stated; <code>null</code> for
		 *         none.
		 */
		Object compute(Object... arguments);

	}

	private final String _name;

	private final boolean _stable;

	private final Computation _value;

	/**
	 * Creates an {@link AgentFact}.
	 *
	 * @param name
	 *        What the fact is called in front of the model.
	 * @param stable
	 *        Whether the value holds for the whole conversation.
	 * @param value
	 *        The computation of the value.
	 */
	public AgentFact(String name, boolean stable, Computation value) {
		_name = name;
		_stable = stable;
		_value = value;
	}

	/** What the fact is called in front of the model. */
	public String name() {
		return _name;
	}

	/** Whether the value holds for the whole conversation. */
	public boolean stable() {
		return _stable;
	}

	/**
	 * Computes the value, or {@code null} when the fact has no value.
	 *
	 * <p>
	 * A fact that cannot be evaluated is dropped with a log line rather than failing the run: the
	 * user asked a question, and losing one line of context is a better answer to a mistyped
	 * expression than no answer at all. A fact whose value is empty or blank is dropped without a
	 * log line: the line {@code - Name: } tells the model nothing and costs tokens on every request.
	 * An application that wants to say "none" gives "none" as the value.
	 * </p>
	 *
	 * @param arguments
	 *        The arguments of the computation.
	 */
	public EnvironmentFact evaluate(Object... arguments) {
		String value;
		try {
			value = label(_value.compute(arguments));
		} catch (RuntimeException ex) {
			// Only the class of the exception goes into the warning: the function may have read the
			// subject of the run, and the message can quote its data.
			Logger.warn("Fact '" + _name + "' could not be evaluated and is left out of the environment ("
				+ ex.getClass().getName() + ").", AgentFact.class);
			Logger.debug("Fact '" + _name + "' could not be evaluated.", ex, AgentFact.class);
			return null;
		}
		if (value == null || value.isBlank()) {
			return null;
		}
		return new EnvironmentFact(_name, value, _stable);
	}

	private static String label(Object value) {
		if (value == null) {
			return null;
		}
		if (value instanceof String text) {
			return text;
		}
		return MetaLabelProvider.INSTANCE.getLabel(value);
	}
}
