/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.script;

import java.util.concurrent.atomic.AtomicBoolean;

import com.top_logic.ai.core.agent.ToolContext;

/**
 * The help a query that failed for how it is written is answered with: the engine's message and
 * the {@link QueryLanguage#READING reading functions} of the query language.
 *
 * <p>
 * One per run, see {@link ToolContext#readingHelp()}. The first failed query of the run gets the
 * whole sheet; a later one gets the message and a line saying that the sheet came with the first:
 * the sheet is still in the run's conversation, and repeating it with every failed attempt costs
 * its length again in every following request. A compaction of the conversation may summarize the
 * sheet away, and the next failed query gets it again ({@link #historyCompacted()}).
 * </p>
 */
public final class ReadingHelp {

	/**
	 * Help that gives the whole sheet with every failure, for a context that is no run of its own
	 * and is shared by unrelated callers.
	 */
	public static final ReadingHelp ALWAYS = new ReadingHelp(false);

	private final boolean _once;

	private final AtomicBoolean _given = new AtomicBoolean();

	/**
	 * Creates the help of a new run: the whole sheet with its first failed query only.
	 */
	public ReadingHelp() {
		this(true);
	}

	private ReadingHelp(boolean once) {
		_once = once;
	}

	/**
	 * The answer to a query that failed for how it is written - it does not compile, or it fails while
	 * it runs.
	 *
	 * @param message
	 *        Why the query failed.
	 */
	public String withHelp(String message) {
		if (_once && _given.getAndSet(true)) {
			return message + "\n\n(The functions of the query language are listed with the first failed query"
				+ " of this run.)";
		}
		return message + "\n\nThe functions of the query language that are verified to work"
			+ " (`m:Item` stands for the qualified names outlineModel or searchModel reported):\n"
			+ QueryLanguage.READING;
	}

	/**
	 * Notes that the run's conversation was compacted: the result that carried the sheet may be
	 * summarized away, so the next failed query gets the whole sheet again.
	 */
	public void historyCompacted() {
		_given.set(false);
	}

}
