/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.environment;

import com.top_logic.basic.Logger;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;

/**
 * A fact as TL-Script, evaluated when a run starts.
 *
 * <p>
 * The one evaluation of every fact an application states: the facts of an agent definition (no
 * arguments), the facts of a chat page (the page inputs as arguments) and the facts of a subject
 * type (the subject as argument). So the rule for a fact without a value is the same at all places:
 * see {@link #evaluate(Object...)}.
 * </p>
 *
 * <p>
 * The expression of an agent and of a subject type is compiled on first use rather than when the
 * configuration is read: it is read while the services start, and the model the expression refers to
 * is not up yet at that point. A page compiles its facts when it is built, so that an expression that
 * does not compile fails the page.
 * </p>
 *
 * @see EnvironmentFact
 */
public final class AgentFact {

	private final String _name;

	private final boolean _stable;

	private final Expr _value;

	private volatile QueryExecutor _compiled;

	/**
	 * Creates an {@link AgentFact} that compiles its expression on first use.
	 *
	 * @param name
	 *        What the fact is called in front of the model.
	 * @param stable
	 *        Whether the value holds for the whole conversation.
	 * @param value
	 *        TL-Script computing the value.
	 */
	public AgentFact(String name, boolean stable, Expr value) {
		_name = name;
		_stable = stable;
		_value = value;
	}

	/**
	 * Creates an {@link AgentFact} of an expression that is compiled already.
	 *
	 * @param name
	 *        What the fact is called in front of the model.
	 * @param stable
	 *        Whether the value holds for the whole conversation.
	 * @param compiled
	 *        The compiled TL-Script computing the value.
	 */
	public AgentFact(String name, boolean stable, QueryExecutor compiled) {
		_name = name;
		_stable = stable;
		_value = null;
		_compiled = compiled;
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
	 * Evaluates the expression, or {@code null} when the fact has no value.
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
	 *        The arguments of the expression.
	 */
	public EnvironmentFact evaluate(Object... arguments) {
		String value;
		try {
			QueryExecutor executor = _compiled;
			if (executor == null) {
				executor = QueryExecutor.compile(_value);
				_compiled = executor;
			}
			value = label(executor.execute(arguments));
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
