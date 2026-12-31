/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.eval;

import java.util.List;

import com.top_logic.ai.core.security.SubjectComputation;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.Subtypes;
import com.top_logic.basic.config.annotation.Subtypes.Subtype;
import com.top_logic.basic.config.annotation.defaults.IntDefault;

/**
 * One business task put to the harness, with everything needed to decide afterwards whether it was
 * done.
 *
 * <p>
 * A scenario is run once per {@link EvalConfig.Arm arm} and per repeat, and each such run is graded
 * independently. It carries no setup of its own: the whole suite runs against one seeded knowledge
 * base, which the suite reseeds between runs, so a scenario describes a task and its
 * {@link #getExpectations() expectations} and nothing else.
 * </p>
 *
 * <h2>The oracle</h2>
 *
 * <p>
 * {@link #getOracle()} is mandatory, and that is the point of it. It is the reference solution -
 * the tool calls a competent operator would make - written down in prose. Without one, a scenario
 * that every model fails is indistinguishable from a scenario that is impossible, and a benchmark
 * whose unsolvable tasks nobody noticed measures nothing. It is not executed; it is read by whoever
 * has to decide whether a red cell is the model's fault.
 * </p>
 */
public interface EvalScenario extends ConfigurationItem {

	/** @see #getId() */
	String ID = "id";

	/** @see #getPrompt() */
	String PROMPT = "prompt";

	/** @see #getFollowUps() */
	String FOLLOW_UPS = "follow-ups";

	/** @see #getReplies() */
	String REPLIES = "replies";

	/** @see #getFiles() */
	String FILES = "files";

	/** @see #getConfirm() */
	String CONFIRM = "confirm";

	/** @see #getSubjectExpression() */
	String SUBJECT_EXPRESSION = "subject-expression";

	/** @see #getOracle() */
	String ORACLE = "oracle";

	/** @see #getArms() */
	String ARMS = "arms";

	/** @see #getRepeats() */
	String REPEATS = "repeats";

	/** @see #getExpectations() */
	String EXPECTATIONS = "expectations";

	/** Value of {@link #getRepeats()} meaning "whatever the suite says". */
	int INHERIT_REPEATS = 0;

	/**
	 * A further message of the user.
	 */
	interface FollowUp extends ConfigurationItem {

		/** @see #getText() */
		String TEXT = "text";

		/**
		 * What the user writes.
		 *
		 * @see #TEXT
		 */
		@Name(TEXT)
		@Mandatory
		String getText();

	}

	/**
	 * What the user answers to a question the agent asks while it works.
	 */
	interface Reply extends ConfigurationItem {

		/** @see #getTo() */
		String TO = "to";

		/** @see #getText() */
		String TEXT = "text";

		/**
		 * A regular expression that must match somewhere in the question or its options, ignoring case.
		 * Empty: every question.
		 *
		 * @see #TO
		 */
		@Name(TO)
		@Nullable
		String getTo();

		/**
		 * What the user answers, in their own words also when the question offers options.
		 *
		 * @see #TEXT
		 */
		@Name(TEXT)
		@Mandatory
		String getText();

	}

	/**
	 * A file the user attaches.
	 */
	interface AttachedFile extends ConfigurationItem {

		/** @see #getResource() */
		String RESOURCE = "resource";

		/**
		 * The file, a resource of the web application, e.g. <code>/WEB-INF/eval/screenshot.png</code>.
		 *
		 * @see #RESOURCE
		 */
		@Name(RESOURCE)
		@Mandatory
		String getResource();

	}

	/**
	 * Identifies the scenario in the CSV and in every report.
	 *
	 * @see #ID
	 */
	@Name(ID)
	@Mandatory
	String getId();

	/**
	 * The user message the run starts from. Without {@link #getFollowUps() follow-ups} and
	 * {@link #getFiles() files}, it is the whole input the model gets, beside the agent's own system
	 * prompt.
	 *
	 * @see #PROMPT
	 */
	@Name(PROMPT)
	@Mandatory
	String getPrompt();

	/**
	 * Computation of the object the run is about, evaluated before each run, after the fixture was
	 * reset.
	 *
	 * <p>
	 * For an agent whose tools derive what they offer from {@code aiRunSubject()}. The agent reads the
	 * object in the environment block of its run, as the line {@code - Subject:}.
	 * </p>
	 *
	 * <p>
	 * As TL-Script an expression without arguments, evaluated with the access rights of the account the
	 * run acts as. If it fails or does not name exactly one object that the account may read, the
	 * scenario could not be run: the model is not asked, and the row does not count.
	 * </p>
	 *
	 * @return <code>null</code> for a run without a subject.
	 *
	 * @see #SUBJECT_EXPRESSION
	 */
	@Name(SUBJECT_EXPRESSION)
	@Nullable
	PolymorphicConfiguration<? extends SubjectComputation> getSubjectExpression();

	/**
	 * What the user writes after each answer, in this order. Empty: the scenario is one message.
	 *
	 * <p>
	 * The messages are written in advance, so each one must fit whatever the answer before it was. The
	 * {@link #getExpectations() expectations} are decided after the last answer, over the calls and
	 * answers of the whole conversation.
	 * </p>
	 *
	 * <p>
	 * A question the agent asks while it works is answered with the next of these messages if none of
	 * the {@link #getReplies() replies} is for it. That message is then not sent again.
	 * </p>
	 *
	 * @see #FOLLOW_UPS
	 */
	@Name(FOLLOW_UPS)
	@EntryTag("follow-up")
	List<FollowUp> getFollowUps();

	/**
	 * What the user answers when the agent asks while it works, instead of in its answer. The first
	 * reply whose {@link Reply#getTo() pattern} matches the question is given, as often as it matches.
	 *
	 * <p>
	 * A question without a reply is answered with the next {@link #getFollowUps() follow-up}. If there is
	 * none left either, the run is stopped at once and fails with the question.
	 * </p>
	 *
	 * @see #REPLIES
	 */
	@Name(REPLIES)
	@EntryTag("reply")
	List<Reply> getReplies();

	/**
	 * The files attached to the {@link #getPrompt() first message}, as files of the chat.
	 *
	 * @see #FILES
	 */
	@Name(FILES)
	@EntryTag("file")
	List<AttachedFile> getFiles();

	/**
	 * What the person does with a tool call that asks for a confirmation.
	 *
	 * @see #CONFIRM
	 */
	@Name(CONFIRM)
	Confirmation getConfirm();

	/**
	 * The documented reference solution: how this task is done, and why the expectations below are
	 * the right ones.
	 *
	 * @see #ORACLE
	 */
	@Name(ORACLE)
	@Mandatory
	String getOracle();

	/**
	 * Which arms this scenario runs on, by {@link EvalConfig.Arm#getName() arm name}; empty means
	 * every arm of the suite.
	 *
	 * <p>
	 * Restricting a scenario to some arms is for a task that only one side can be asked - a
	 * capability an arm's agent definition does not carry, say. Narrowing it to save money makes the
	 * matrix unbalanced and the pass rates incomparable, so prefer dropping repeats.
	 * </p>
	 *
	 * @see #ARMS
	 */
	@Name(ARMS)
	@Format(CommaSeparatedStrings.class)
	List<String> getArms();

	/**
	 * How often each arm runs this scenario, or {@link #INHERIT_REPEATS} to take the suite's
	 * default.
	 *
	 * <p>
	 * Repeats exist because no provider here offers a sampling seed and temperature is not a fix:
	 * lowering it trades one kind of variance for another and can bias the result. So a cell is
	 * reported as k of n, never as a single pass or fail.
	 * </p>
	 *
	 * @see #REPEATS
	 */
	@Name(REPEATS)
	@IntDefault(INHERIT_REPEATS)
	int getRepeats();

	/**
	 * What must hold after the run. All of them must pass for the run to count as passed.
	 *
	 * <p>
	 * Must not be empty - a scenario that asserts nothing would report a pass for every model.
	 * </p>
	 *
	 * @see #EXPECTATIONS
	 */
	@Name(EXPECTATIONS)
	@Subtypes({
		@Subtype(tag = KbQuery.TAG_NAME, type = KbQuery.class),
		@Subtype(tag = ToolSequence.TAG_NAME, type = ToolSequence.class),
		@Subtype(tag = Presented.TAG_NAME, type = Presented.class),
		@Subtype(tag = CitationExpectation.TAG_NAME, type = CitationExpectation.class),
		@Subtype(tag = AnswerExpectation.TAG_NAME, type = AnswerExpectation.class),
		@Subtype(tag = JudgeExpectation.TAG_NAME, type = JudgeExpectation.class),
	})
	List<Expectation> getExpectations();
}
