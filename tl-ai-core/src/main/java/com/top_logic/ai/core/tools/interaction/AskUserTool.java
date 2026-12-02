/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.interaction;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.concurrent.TimeoutException;

import com.top_logic.ai.tool.api.AnswerMarking;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.P;
import com.top_logic.ai.tool.api.ToolExecutionContext;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMethod;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.approval.InteractionTimeoutService;
import com.top_logic.ai.core.agent.approval.UserInteractionRequest;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.approval.UserInteractionStoreBinding;
import com.top_logic.ai.core.citation.ReadingListBinding;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.ExecutionHandle;
import com.top_logic.ai.core.execution.InteractionRecorder;
import com.top_logic.ai.core.tools.memory.MemoryConsentBinding;

/**
 * Tool for the Orchestrator to interact with the user.
 *
 * <p>
 * Supports two interaction types:
 * </p>
 * <ul>
 * <li>{@code "text"} — Free text input. Returns the user's text.</li>
 * <li>{@code "choice"} — Option selection. Returns the selected option label(s). The user can
 * always answer in their own words as well, instead of an option or beside the options they
 * picked; that text comes back marked as theirs, see {@link #answer(String, String)}.</li>
 * </ul>
 *
 * <p>
 * The tool parks the agent thread until somebody answers, so it needs somebody to be there. In an
 * {@link ToolExecutionContext#attended() unattended} run - a scheduled {@code AgentTask}, a request
 * through the MCP endpoint - it answers {@link #NOBODY_TO_ASK} at once instead. The same holds for a
 * run that cannot store the question addressed to an account (a run that is not recorded, a
 * conversation without an owner): a question is answered only through its stored request.
 * </p>
 */
public class AskUserTool {

	/** Maximum number of options allowed for choice interactions. */
	private static final int MAX_CHOICE_OPTIONS = 5;

	/** How long a question waits for its answer. */
	private final Supplier<Duration> _timeout;

	/** The tool as the registry creates it: a question waits as long as the application configures. */
	public AskUserTool() {
		this(InteractionTimeoutService::questionTimeout);
	}

	/** The tool with a wait of its own, for a test that cannot wait minutes. */
	AskUserTool(Supplier<Duration> timeout) {
		_timeout = timeout;
	}

	/**
	 * What an {@link ToolExecutionContext#attended() unattended} run is told instead of being parked
	 * on a question nobody will read.
	 *
	 * <p>
	 * Phrased as an instruction the model can act on in the same turn: it names the situation, says
	 * that retrying is pointless, and gives the two things left to do. An unattended run that keeps
	 * asking would otherwise burn its turns on the same refusal.
	 * </p>
	 *
	 * <p>
	 * It is a tool <em>result</em>, not an exception: the run continues and the model decides. A
	 * scheduled prompt that ends up needing a human is a prompt to fix, and the recorded transcript
	 * of the run shows exactly where it asked.
	 * </p>
	 */
	static final String NOBODY_TO_ASK =
		"error: No user is present in this run - it was started by a schedule or by a program, not by "
			+ "a person, so nothing can answer a question. Do not call askUser again in this run. "
			+ "Either decide yourself, using the information you already have and stating the "
			+ "assumption you made, or stop and write a final answer naming what you would have "
			+ "needed to ask.";

	/**
	 * What the model is told when nobody answered its question in time.
	 *
	 * <p>
	 * A question is asked because the decision is the user's, so an unanswered one is no consent.
	 * The answer used to tell the model to go on with an option of its own choice and finish the work:
	 * in one run it then created a methodology the person had not accepted. Before that, the
	 * answer said "write your final answer and ask how they would like to proceed", and a model took a
	 * step nobody asked for: it deleted the document it had just made and built another one. The model
	 * is now told to write nothing the question was about, to delete or replace nothing, and to end the
	 * turn with the question open in its answer - the person answers it with the next message.
	 * </p>
	 */
	static String timedOut(Duration waited) {
		long minutes = Math.max(1, waited.toMinutes());
		return "Nobody answered within " + minutes + (minutes == 1 ? " minute" : " minutes")
			+ ", and nobody will in this turn. The decision belongs to the user, and an unanswered "
			+ "question is not consent. Do not call askUser again. Do not create, change or delete "
			+ "anything that the question was about. Never delete or replace work because a question "
			+ "stayed open. Write your final answer now and end the turn: say what you did, then ask the "
			+ "open question again in the answer, with its options, so that the user can answer it in "
			+ "the next message.";
	}

	/**
	 * Ask the user a question and wait for their response.
	 *
	 * @param question The question to present to the user.
	 * @param header   Short label (e.g. "Clarify", "Choose").
	 * @param type     Type: "text" for free text input, "choice" for option selection.
	 * @param options  For "choice": JSON array of options, e.g.
	 *                 [{"label":"Option A","description":"..."}]. Ignored for other types.
	 * @return The user's response as a string.
	 */
	@ToolMethod(description = "Ask the user a question and wait for their response. "
		+ "Use for clarifying ambiguous requests, presenting choices, or getting feedback on plans. "
		+ "For a 'choice' question the user can always answer in their own words instead of picking "
		+ "an option, or in addition to the options they picked; such an answer is marked as written "
		+ "in the user's own words. Act on what the user wrote, even if it matches none of your "
		+ "options.",
		mode = ToolMode.READ, group = ToolGroups.INTERACTION,
		// The answer comes from the principal this run serves, and is meant to be acted on.
		marking = AnswerMarking.NONE)
	public String askUser(
			@P("The question to present") String question,
			@P("Short label (e.g. 'Clarify', 'Choose')") String header,
			@P("Type: 'text' for free text input, "
				+ "'choice' for option selection") String type,
			@P("For 'choice': JSON array of options (max 5), either bare strings "
				+ "e.g. [\"Option A\", \"Option B\"] or objects "
				+ "e.g. [{\"label\":\"Option A\",\"description\":\"...\"}]. "
				+ "Ignored for other types.") String options,
			@P("For 'choice': allow multiple selections. Defaults to false.") Boolean multiSelect,
			ToolExecutionContext context) {

		// Asked before anything is created or recorded: a run with nobody in it must fail here and
		// now, not park its thread for the 30 minutes of the interaction timeout and then report a
		// timeout to a model that cannot tell the two apart. Keyed on the context, which the entry
		// point sets, and never on what the prompt says - a prompt is the model's input, not a gate.
		if (!context.attended()) {
			Logger.info("askUser refused: this run has no user to ask (question: " + header + ").",
				AskUserTool.class);
			return NOBODY_TO_ASK;
		}

		UserInteractionStore store = UserInteractionStoreBinding.getStore();
		if (store == null) {
			Logger.warn("No UserInteractionStore bound — returning empty response", AskUserTool.class);
			return "";
		}

		// Validate choice options count
		if ("choice".equals(type) && options != null && !options.isEmpty()) {
			int optionCount = countJsonArrayElements(options);
			if (optionCount > MAX_CHOICE_OPTIONS) {
				return "error: Too many options (" + optionCount + "). Maximum is " + MAX_CHOICE_OPTIONS
					+ ". Reduce the number of options and try again.";
			}
		}

		// Stored before the question can be seen in the store: a channel answers through the stored
		// request, also at once. A run that cannot store it has nobody to ask and does not wait.
		boolean multi = multiSelect != null && multiSelect;
		String interactionId = InteractionRecorder.begin(currentHandle(context),
			new AgentExecutionStore.NewInteraction(
				"choice".equals(type) ? AgentExecutionStore.InteractionType.CHOICE
					: AgentExecutionStore.InteractionType.QUESTION,
				"interaction-" + UUID.randomUUID(), header, question, options, null, multi,
				store.responderKind(), store.asker()));
		if (interactionId == null) {
			Logger.info("askUser refused: nobody can be asked in this run (question: " + header + ").",
				AskUserTool.class);
			return NOBODY_TO_ASK;
		}
		UserInteractionRequest request = store.createRequest(interactionId, question, header, type, options, multi);
		Logger.info("User interaction requested (id: " + request.getId() + ", type: " + type
			+ ", header: " + header + ")", AskUserTool.class);

		// While parked on the future below this thread cannot observe the cooperative
		// cancellation flag. Register a listener that resolves the request as "cancelled" when
		// the run (or this subagent) is cancelled, so the wait ends promptly instead of hanging
		// until the interaction timeout. This is what makes cancelling a subagent that is
		// waiting on a question actually stop it.
		CancellationToken cancellation = context.cancellationToken();
		CancellationToken.Registration cancelHook =
			cancellation.onCancel(() -> UserInteractionStore.completeWait(request.getId(), "cancelled", null));

		try {
			String response = request.getFuture().get(
				_timeout.get().toMillis(), TimeUnit.MILLISECONDS);
			Logger.info("User responded to interaction " + request.getId() + ": " + response,
				AskUserTool.class);
			if ("cancelled".equals(response)) {
				InteractionRecorder.resolve(interactionId,
					AgentExecutionStore.InteractionState.CANCELLED, null);
				return "The user cancelled this request. Do not retry the same question. "
					+ "Instead, write your final answer acknowledging the cancellation and ask "
					+ "the user how they would like to proceed (without using the askUser tool).";
			}
			return answered(interactionId, question, type, response, request.getOwnWords());
		} catch (TimeoutException e) {
			// The wait ends here, before the stored request is read: what follows is the run's own
			// record of the end of its wait.
			store.discardRequest(request.getId());
			// The stored request is the one truth: a reply that it took just before the deadline
			// counts, also when it reaches this wait only now. The stored reply is the text the model
			// is told, with the own words of a choice in it.
			String stored = InteractionRecorder.timeOut(interactionId);
			if (stored != null) {
				Logger.info("User interaction " + request.getId() + " was answered before its deadline.",
					AskUserTool.class);
				return answered(interactionId, question, type, stored, null);
			}
			Logger.warn("User interaction timed out (id: " + request.getId() + ")", AskUserTool.class);
			return timedOut(_timeout.get());
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			Logger.info("User interaction interrupted/cancelled (id: " + request.getId() + ")",
				AskUserTool.class);
			InteractionRecorder.resolve(interactionId,
				AgentExecutionStore.InteractionState.CANCELLED, null);
			return "The user cancelled this request. Do not retry the same question. "
				+ "Instead, write your final answer acknowledging the cancellation and ask "
				+ "the user how they would like to proceed (without using the askUser tool).";
		} catch (Exception e) {
			Logger.error("User interaction failed (id: " + request.getId() + "): " + e.getMessage(),
				e, AskUserTool.class);
			InteractionRecorder.resolve(interactionId,
				AgentExecutionStore.InteractionState.CANCELLED, "error: " + e.getMessage());
			return "error: " + ExceptionUtil.reason(e);
		} finally {
			cancelHook.close();
			// No wait outlives the question, whatever ended it: an interrupt or a failure leaves no
			// waiting entry in the process and no question in the store that nobody waits for.
			store.discardRequest(request.getId());
		}
	}

	/**
	 * Records the answer of the user and returns what the model is told.
	 *
	 * @param response
	 *        The response the user sent: the picked labels of a choice, or the text of a text
	 *        question.
	 * @param ownWords
	 *        What the user wrote in their own words for a choice question, or <code>null</code>.
	 */
	private static String answered(String interactionId, String question, String type, String response,
			String ownWords) {
		String answer = answer(response, ownWords);
		InteractionRecorder.resolve(interactionId,
			AgentExecutionStore.InteractionState.RESOLVED, answer);
		// What the user answered is also the only thing that can agree to a memory being kept
		// in this turn. Recorded here, where the question and the answer are both known, so
		// that the remember tool asks a record built from what the user said rather than from
		// what the model reports the user said. See MemoryConsent.
		MemoryConsentBinding.recordAnswer(question, isBlank(ownWords) ? response
			: isBlank(response) ? ownWords : response + "\n" + ownWords);
		// An address the user wrote is given to this run, as one in the user's message is (URL
		// provenance). The picked options of a choice are not the user's words but the model's.
		if (!"choice".equals(type)) {
			ReadingListBinding.givenAddressesIn(response);
		}
		ReadingListBinding.givenAddressesIn(ownWords);
		return answer;
	}

	/**
	 * What the model is told the user answered.
	 *
	 * <p>
	 * The picked options as they are, which is what this tool always answered. Text the user wrote in
	 * their own words is marked as such, so that the model cannot take it for one of the labels it
	 * offered - and does not drop it for matching none of them.
	 * </p>
	 *
	 * <p>
	 * Internal to the engine: {@link com.top_logic.ai.core.interaction.Interactions} stores a reply
	 * in this form, so that the run and the stored request hold the same text.
	 * </p>
	 *
	 * @param picked
	 *        The response the user sent: the picked labels of a choice, or the text of a text
	 *        question; may be empty when the user only wrote in their own words.
	 * @param ownWords
	 *        What the user wrote in their own words for a choice question, or <code>null</code>.
	 */
	@FrameworkInternal
	public static String answer(String picked, String ownWords) {
		if (isBlank(ownWords)) {
			return picked;
		}
		String written = ownWords.strip();
		if (isBlank(picked)) {
			return "The user picked none of the offered options and answered in their own words:\n"
				+ written;
		}
		return "The user picked: " + picked + "\nIn addition, the user wrote in their own words:\n"
			+ written;
	}

	private static boolean isBlank(String text) {
		return text == null || text.isBlank();
	}

	/**
	 * The recorded execution of the current run, or <code>null</code> when the run is not
	 * recorded (interaction persistence is then skipped).
	 */
	private static ExecutionHandle currentHandle(ToolExecutionContext context) {
		return context instanceof ToolContext toolContext ? toolContext.executionHandle() : null;
	}

	/**
	 * Counts top-level elements in a JSON array string by counting commas between objects. Returns 0
	 * if the string is not a valid JSON array.
	 */
	private static int countJsonArrayElements(String jsonArray) {
		String trimmed = jsonArray.trim();
		if (!trimmed.startsWith("[") || !trimmed.endsWith("]")) {
			return 0;
		}
		String inner = trimmed.substring(1, trimmed.length() - 1).trim();
		if (inner.isEmpty()) {
			return 0;
		}
		int count = 0;
		int depth = 0;
		for (int i = 0; i < inner.length(); i++) {
			char c = inner.charAt(i);
			if (c == '{' || c == '[') {
				if (depth == 0 && c == '{') {
					count++;
				}
				depth++;
			} else if (c == '}' || c == ']') {
				depth--;
			}
		}
		return count;
	}
}
