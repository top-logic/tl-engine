/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.eval;

import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;

/**
 * An {@link Expectation} on the words of the answer, for a fact it must name, e.g. the number of an
 * issue.
 *
 * <p>
 * In a scenario with {@link EvalScenario#getFollowUps() follow-ups}, the answers to all messages are
 * looked at together. The patterns are regular expressions, found anywhere in the text without
 * regard to case. What takes an opinion is the business of a {@link JudgeExpectation}.
 * </p>
 *
 * <pre>
 * &lt;answer label="names-the-issue" contains="#17"/&gt;
 * </pre>
 */
@TagName(AnswerExpectation.TAG_NAME)
public interface AnswerExpectation extends Expectation {

	/** The XML tag this expectation is written as. */
	String TAG_NAME = "answer";

	/** @see #getContains() */
	String CONTAINS = "contains";

	/** @see #getLacks() */
	String LACKS = "lacks";

	/**
	 * What the answer must contain. Empty: any answer that is not blank.
	 *
	 * @see #CONTAINS
	 */
	@Name(CONTAINS)
	@Nullable
	String getContains();

	/**
	 * What the answer must not contain. Empty: no such condition.
	 *
	 * @see #LACKS
	 */
	@Name(LACKS)
	@Nullable
	String getLacks();

}
