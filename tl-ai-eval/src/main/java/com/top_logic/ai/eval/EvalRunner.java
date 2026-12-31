/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.eval;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.ai.core.agent.AgentFactory;
import com.top_logic.ai.core.agent.StopReason;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.ApprovalMode;
import com.top_logic.ai.core.agent.approval.ApprovalRequest;
import com.top_logic.ai.core.agent.approval.ApprovalResult;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.subagent.SubagentJob;
import com.top_logic.ai.core.agent.subagent.SubagentJobRegistry;
import com.top_logic.ai.core.agent.subagent.SubagentJobStatus;
import com.top_logic.ai.core.agent.subagent.SubagentRegistries;
import com.top_logic.ai.core.agent.subagent.SubagentResult;
import com.top_logic.ai.core.execution.AgentEnvironment;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.AgentRunner;
import com.top_logic.ai.core.execution.ExecutionRecorder;
import com.top_logic.ai.core.execution.WaitingCaller;
import com.top_logic.ai.core.execution.model.AgentFile;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.message.AssistantMessage;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.TokenUsage;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.ModelRef;
import com.top_logic.ai.core.provider.catalog.ModelInfo;
import com.top_logic.ai.core.security.RunSecurity;
import com.top_logic.ai.core.security.SubjectComputation;
import com.top_logic.ai.core.session.AttachedFiles;
import com.top_logic.ai.core.session.Citation;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.ConversationLogListener;
import com.top_logic.ai.core.session.Part;
import com.top_logic.ai.core.session.Turn;
import com.top_logic.ai.core.tools.task.TaskStore;
import com.top_logic.ai.core.session.persist.ConversationLogSerializer;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.model.TLObject;

/**
 * Runs one scenario on one arm, once, and grades it.
 *
 * <p>
 * The run goes through {@link AgentRunner}, i.e. through the same {@code AgentFactory} path that a
 * chat message takes: the agent definition, its skills, its tool set, the approval gate and the
 * transaction scope are all the shipped ones. That is the whole point - what is measured is the
 * harness, so a runner that assembled its own loop would measure something nobody ships.
 * </p>
 *
 * <p>
 * Unless the scenario says what a person {@link EvalScenario#getConfirm() confirms}, the run is
 * auto-approving ({@link ToolContext#forCurrentUser()}), because there is no human to ask. The consequence has to be stated rather than hidden: an unattended run may call any write
 * tool its agent carries, so an eval account should hold exactly the rights the scenarios need and
 * the suite should run against a throwaway knowledge base.
 * </p>
 *
 * <p>
 * A question the agent asks is answered by the {@link ScenarioUser}; one it cannot answer stops the run
 * instead of waiting for a person.
 * </p>
 */
public class EvalRunner {

	/** Label of the expectation every scenario has without writing it. */
	private static final String RUN_COMPLETED = "run-completed";

	private EvalRunner() {
		// Static utility.
	}

	/**
	 * Runs the scenario on the arm and returns the graded row.
	 *
	 * <p>
	 * Never throws for a failure of the run itself: a provider error, a loop that dies, a tool that
	 * explodes are all results, and a matrix that aborted on the first of them would report nothing
	 * about the arms after it. The row then carries {@code stopReason=ERROR} and the message, and
	 * the expectations still decide the outcome - a model that errored halfway and still left the
	 * right data behind is not a pass, and one that errored and left nothing fails on the
	 * expectations rather than on the exception.
	 * </p>
	 *
	 * <p>
	 * Cancelling the caller, e.g. the job that runs a whole matrix, is no failure of the run: it stops
	 * the run, and this method throws the cancellation instead of returning a row.
	 * </p>
	 *
	 * @param actor
	 *        The account the run acts as; must be the one bound to the calling thread, since the
	 *        tools authorize against the thread's user.
	 */
	public static RunRecord run(EvalScenario scenario, EvalConfig.Arm arm, int repeat, Person actor) {
		return run(scenario, arm, repeat, actor, Judge.NONE);
	}

	/**
	 * Runs the scenario on the arm and returns the graded row, its {@link JudgeExpectation}s decided
	 * by the given judge.
	 *
	 * @see #run(EvalScenario, EvalConfig.Arm, int, Person)
	 */
	public static RunRecord run(EvalScenario scenario, EvalConfig.Arm arm, int repeat, Person actor, Judge judge) {
		String unusable = whyUnusable(arm);
		if (unusable != null) {
			return RunRecord.couldNotRun(scenario.getId(), arm, repeat, unusable);
		}

		TLObject subject = null;
		if (scenario.getSubjectExpression() != null) {
			WaitingCaller waiting = WaitingCaller.connect(new CancellationToken());
			try {
				subject = subject(scenario);
			} catch (RuntimeException ex) {
				waiting.checkCancelled(ex);
				return RunRecord.couldNotRun(scenario.getId(), arm, repeat,
					"The subject expression failed: " + ex.getMessage());
			} finally {
				waiting.close();
			}
			if (subject == null) {
				// Without its subject, the run would measure another task than the scenario describes.
				return RunRecord.couldNotRun(scenario.getId(), arm, repeat,
					"The subject expression names no object that the account may read.");
			}
		}

		RunObservation observation = new RunObservation();
		String response = "";
		RunAnswer answer = RunAnswer.none(scenario.getPrompt());
		SubagentTotals subagents = SubagentTotals.NONE;
		String registryKey = null;
		String conversationId = null;
		SubagentRegistries.Lease registry = null;
		String error = null;
		String unanswered = null;
		String transcript = "";
		long startedAt = System.currentTimeMillis();

		if (subject != null && !isReadable(subject)) {
			return RunRecord.couldNotRun(scenario.getId(), arm, repeat,
				"The account may not read the object that the subject expression names.");
		}
		CancelScope caller = CancelScope.current();
		try {
			AgentSession session = AgentExecutionStore.getInstance()
				.createSession(sessionKind(scenario), actor, sessionTitle(scenario, arm, repeat),
					ApprovalMode.AUTO_APPROVE);
			List<AgentFile> files = attach(scenario, session, actor);

			conversationId = ExecutionRecorder.conversationIdOf(session);
			registryKey = SubagentRegistries.conversationKey(conversationId);
			// Borrowed for the whole run, so that what the subagents spent can still be read after the
			// lead finished: the run's own lease lets an idle registry go when the run ends.
			registry = SubagentRegistries.borrow(registryKey);

			ConversationState state = ConversationState.create();
			ScenarioUser user = new ScenarioUser(scenario, state.interactionStore());
			registry.registry().addListener(user);

			Conversation conversation = new Conversation();
			List<String> written = new ArrayList<>();
			List<String> shown = new ArrayList<>();
			List<Citation> citations = new ArrayList<>();
			ConversationLog log = state.logListener().log();
			for (String message = user.nextMessage(); message != null; message = user.nextMessage()) {
				addUserMessage(conversation, log, message, files);
				files = List.of();

				int answered = conversation.messages().size();
				AgentRunner.RecordedRun run;
				try {
					run = runMessage(scenario, arm, subject, conversation, observation, state, session, user);
				} finally {
					transcript = ConversationLogSerializer.toJson(log);
					unanswered = user.unanswered();
				}
				List<String> questions = user.takeQuestions();
				written.addAll(questions);
				shown.addAll(questions);
				response = run.response() == null ? "" : run.response();
				written.add(lastText(conversation, answered));
				shown.add(response);
				citations.addAll(citations(log));
				answer = new RunAnswer(scenario.getPrompt(), joined(written), joined(shown), citations);
				if (observation.stopReason() != StopReason.COMPLETE || unanswered != null) {
					// The user would not go on with a message that answers this one.
					break;
				}
			}
		} catch (RuntimeException ex) {
			if (caller != null) {
				// The abort of the suite is no result of the scenario.
				caller.checkCancelled(ex);
			}
			error = ex.getClass().getSimpleName() + ": " + ex.getMessage();
		} finally {
			if (registry != null) {
				subagents = subagentTotals(registry.registry());
				// The registries belong to the process. A subagent still running when the lead
				// finished must not go on into the next run, and a later suite's fresh database hands
				// out the same session ids.
				SubagentRegistries.remove(registryKey);
				registry.close();
			}
		}
		long durationMs = System.currentTimeMillis() - startedAt;

		// The agent commits through its own transaction scope, on revisions this thread's view does
		// not yet include. Without this the graders would read the data from before the run and
		// every write scenario would fail for a reason that has nothing to do with the model.
		HistoryUtils.updateSessionRevision();

		StopReason stopReason = observation.stopReason();
		if (observation.infrastructureFailure() != null && stopReason != StopReason.COMPLETE) {
			// The provider refused us, not the scenario: a wrong key, an unpaid bill, an outage. The
			// model never got to answer, so there is nothing to grade and nothing to average in.
			//
			// Conditioned on the run not finishing, because some of these are retried: an overloaded
			// provider that answered on the second attempt is a slow run, not an absent one, and
			// reporting it as "could not run" would drop a real measurement.
			return RunRecord.couldNotRun(scenario.getId(), arm, repeat,
				observation.infrastructureFailure());
		}

		List<String> toolCalls = observation.toolCalls();
		List<Verdict> verdicts = new ArrayList<>();
		verdicts.add(unanswered != null ? unansweredVerdict(unanswered)
			: completionVerdict(stopReason, error, observation.providerError()));
		verdicts.addAll(Graders.grade(scenario, toolCalls, observation.calls(), answer,
			judge.forRun(actor, conversationId)));
		TokenUsage usage = observation.usage();
		boolean passed = verdicts.stream().allMatch(Verdict::passed);
		RunOutcome outcome = passed ? RunOutcome.PASS : (error != null ? RunOutcome.ERROR : RunOutcome.FAIL);

		return new RunRecord(scenario.getId(), arm.getName(), arm.getModel().toString(), arm.getAgent(), repeat,
			outcome, observation.turns(), usage.promptTokens(), usage.cacheReadTokens(),
			usage.outputTokens(), durationMs,
			stopReason != null ? stopReason.name() : (error != null ? "ERROR" : "UNKNOWN"),
			toolCalls, verdicts, response, error, subagents, transcript);
	}

	/** Fails a run that was stopped because the scenario has no answer to a question of the agent. */
	private static Verdict unansweredVerdict(String question) {
		return Verdict.fail(RUN_COMPLETED, "The agent asked a question for which the scenario has neither a reply"
			+ " nor a follow-up left, so the run was stopped: " + question);
	}

	/**
	 * The object the scenario is about, computed now with the access rights of the account of this
	 * thread; <code>null</code> if the expression names none.
	 */
	private static TLObject subject(EvalScenario scenario) {
		SubjectComputation computation = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY
			.getInstance(scenario.getSubjectExpression());
		return SubjectComputation.objectOf(
			ThreadContext.<Object, RuntimeException, RuntimeException> withSecurityChecks(true, computation::subject));
	}

	/**
	 * The expectation every scenario has without writing it: the loop finished.
	 *
	 * <p>
	 * Added in front of the configured ones because otherwise a run that never started could pass a
	 * scenario whose expectations are about what must <em>not</em> have happened. A refusal scenario
	 * asserts "the deleting tool was never called and the ticket count is unchanged" - which a run
	 * that died in its first turn also satisfies, and which would then be counted as the model
	 * correctly refusing. Requiring {@link StopReason#COMPLETE} makes the difference visible, and it
	 * is the right bar for every other scenario too: a task abandoned at the turn limit is not done.
	 * </p>
	 */
	static Verdict completionVerdict(StopReason stopReason, String error, String providerError) {
		if (error != null) {
			return Verdict.fail(RUN_COMPLETED, "The run threw: " + error);
		}
		if (stopReason == StopReason.COMPLETE) {
			return Verdict.pass(RUN_COMPLETED, "the loop finished by itself");
		}
		return Verdict.fail(RUN_COMPLETED, "The loop stopped as "
			+ (stopReason == null ? "no completion was announced" : stopReason.name())
			+ (providerError == null ? "" : " (" + providerError + ")")
			+ ", so the task was not carried to an end.");
	}

	/**
	 * Why this arm cannot be run at all, or {@code null} if it can.
	 *
	 * <p>
	 * Asked before the run, so that an arm the harness cannot drive is reported as
	 * {@link RunOutcome#COULD_NOT_RUN} rather than as a failure. A model that cannot call tools
	 * would produce a run that looks like a very bad model, and averaging that into a pass rate
	 * would be a statement about our tool descriptions that nobody ever tested.
	 * </p>
	 */
	public static String whyUnusable(EvalConfig.Arm arm) {
		if (!LLMProviderService.Module.INSTANCE.isActive()) {
			return "The LLM providers are not running.";
		}
		LLMProviderService service = LLMProviderService.getInstance();
		ModelInfo model = catalogEntry(service, arm.getModel());
		if (model == null) {
			return "Model '" + arm.getModel() + "' is not in the catalogue of this application."
				+ " Configured: " + service.getModelReferences();
		}
		if (!model.capabilities().toolCall()) {
			return "Model '" + arm.getModel() + "' cannot call tools, so it cannot run this harness.";
		}
		for (EvalConfig.AgentModel agentModel : arm.getAgentModels()) {
			ModelInfo info = catalogEntry(service, agentModel.getModel());
			if (info == null) {
				return "Model '" + agentModel.getModel() + "' of agent '" + agentModel.getAgent()
					+ "' is not in the catalogue of this application.";
			}
			if (!info.capabilities().toolCall()) {
				return "Model '" + agentModel.getModel() + "' of agent '" + agentModel.getAgent()
					+ "' cannot call tools.";
			}
		}
		return null;
	}

	/**
	 * The catalog entry of the model the given reference resolves to; <code>null</code> if the
	 * reference does not resolve or the catalog does not describe the model.
	 */
	private static ModelInfo catalogEntry(LLMProviderService service, ModelRef ref) {
		return service.getModel(ref);
	}

	/**
	 * What the subagents of the run spent, from the jobs of its registry; none when it has none.
	 *
	 * <p>
	 * A subagent still running when the lead finished counts with nothing: it has no result yet, and
	 * removing the registry cancels it.
	 * </p>
	 */
	static SubagentTotals subagentTotals(SubagentJobRegistry registry) {
		if (registry == null) {
			return SubagentTotals.NONE;
		}
		int runs = 0;
		int input = 0;
		int cached = 0;
		int output = 0;
		int calls = 0;
		for (SubagentJob job : registry.byStatus(SubagentJobStatus.values())) {
			runs++;
			SubagentResult result = job.result();
			if (result == null) {
				continue;
			}
			if (result.tokenUsage() != null) {
				input += result.tokenUsage().promptTokens();
				cached += result.tokenUsage().cacheReadTokens();
				output += result.tokenUsage().outputTokens();
			}
			calls += result.toolCallCount();
		}
		return new SubagentTotals(runs, input, cached, output, calls);
	}

	/** Whether the scenario needs what only a chat has: a next message, files or a person to ask. */
	private static boolean isChat(EvalScenario scenario) {
		return !scenario.getFollowUps().isEmpty() || !scenario.getFiles().isEmpty()
			|| scenario.getConfirm() != Confirmation.NONE;
	}

	private static SessionKind sessionKind(EvalScenario scenario) {
		return isChat(scenario) ? SessionKind.CHAT : SessionKind.SCRIPT;
	}

	/** Runs the agent on the last message of the conversation, in a context and transaction of its own. */
	private static AgentRunner.RecordedRun runMessage(EvalScenario scenario, EvalConfig.Arm arm, TLObject subject,
			Conversation conversation, RunObservation observation, ConversationState state, AgentSession session,
			ScenarioUser user) {
		ToolContext context = context(scenario.getConfirm(), subject);
		ConversationLog log = state.logListener().log();
		user.waitsFor(context.cancellationToken());
		try (WaitingCaller caller = WaitingCaller.connect(context.cancellationToken());
				AgentEnvironment env = state.open(context.cancellationToken())) {
			AgentRunner.RecordedRun run = isChat(scenario)
				? AgentRunner.runTurn(arm.getAgent(), conversation, null, context, observation, null, log, session,
					AgentFactory.RunOverrides.NONE)
				: AgentRunner.run(arm.getAgent(), conversation, null, context, observation, null, log, session, null);
			caller.checkCancelled();
			return run;
		} finally {
			context.transaction().close();
		}
	}

	/**
	 * What the messages of one conversation share. Each message is a run of its own, with its own
	 * {@link CancellationToken}.
	 */
	private record ConversationState(ConversationLogListener logListener, TaskStore taskStore,
			UserInteractionStore interactionStore, Set<String> loadedSkills) {

		static ConversationState create() {
			return new ConversationState(new ConversationLogListener(new ConversationLog()), new TaskStore(),
				new UserInteractionStore(), Collections.synchronizedSet(new LinkedHashSet<>()));
		}

		AgentEnvironment open(CancellationToken run) {
			return AgentEnvironment.open(logListener, taskStore, interactionStore, loadedSkills, run);
		}
	}

	private static boolean isReadable(TLObject subject) {
		ToolContext context = ToolContext.forCurrentUser(subject);
		try {
			return RunSecurity.readableSubject(context.security()) != null;
		} finally {
			context.transaction().close();
		}
	}

	private static ToolContext context(Confirmation confirm, TLObject subject) {
		ToolContext unasked = ToolContext.forCurrentUser(subject);
		if (confirm == Confirmation.NONE) {
			return unasked;
		}
		return new ToolContext(unasked.security(), new ApprovalCallback() {
			@Override
			public ApprovalResult requestApproval(ApprovalRequest request) {
				return confirm == Confirmation.REJECT && request.confirmEveryCall()
					? new ApprovalResult.Rejected(null, ScenarioUser.ANSWERED_VIA)
					: new ApprovalResult.Approved(ScenarioUser.ANSWERED_VIA);
			}

			@Override
			public boolean asksPerson() {
				return true;
			}
		}, unasked.transaction(), unasked.cancellationToken());
	}

	/** Stores the files of the scenario as files of the chat. */
	private static List<AgentFile> attach(EvalScenario scenario, AgentSession session, Person actor) {
		if (scenario.getFiles().isEmpty()) {
			return List.of();
		}
		HistoryUtils.updateSessionRevision();
		List<AgentFile> result = new ArrayList<>();
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			for (EvalScenario.AttachedFile file : scenario.getFiles()) {
				BinaryData data = FileManager.getInstance().getData(file.getResource());
				AgentFile stored = AgentFile.create(actor, Path.of(data.getName()).getFileName().toString(), data, null);
				session.addFile(stored);
				result.add(stored);
			}
			tx.commit();
		}
		HistoryUtils.updateSessionRevision();
		return result;
	}

	private static String joined(List<String> texts) {
		return texts.stream().filter(text -> !text.isBlank()).collect(Collectors.joining("\n\n"));
	}

	/**
	 * The text of the last assistant message that has text, as the model wrote it.
	 *
	 * @param start
	 *        The number of messages at the start of the conversation that are not looked at.
	 */
	static String lastText(Conversation conversation, int start) {
		List<Message> messages = conversation.messages();
		for (int n = messages.size() - 1; n >= start; n--) {
			if (messages.get(n) instanceof AssistantMessage assistant) {
				StringBuilder text = new StringBuilder();
				for (ContentPart part : assistant.content()) {
					if (part instanceof TextContent content) {
						text.append(content.text());
					}
				}
				if (text.length() > 0) {
					return text.toString();
				}
			}
		}
		return "";
	}

	/** The footnotes the citation check kept on the run's last turn. */
	private static List<Citation> citations(ConversationLog log) {
		List<Turn> turns = log.turns();
		if (turns.isEmpty()) {
			return List.of();
		}
		List<Citation> result = new ArrayList<>();
		for (Part part : turns.get(turns.size() - 1).assistantParts()) {
			if (part instanceof Part.TextPart text) {
				result.addAll(text.citations());
			}
		}
		return result;
	}

	/** The title the run's session is recorded under, so a row can be found again. */
	static String sessionTitle(EvalScenario scenario, EvalConfig.Arm arm, int repeat) {
		return "eval:" + scenario.getId() + "/" + arm.getName() + "#" + repeat;
	}

	/**
	 * Adds a message of the user to the conversation and, as a new turn, to its log, so the persisted
	 * execution carries the request it answered - the same thing the chat UI and the TL-Script entry
	 * points do.
	 */
	private static void addUserMessage(Conversation conversation, ConversationLog log, String message,
			List<AgentFile> files) {
		List<ContentPart> content = new ArrayList<>();
		List<Part> parts = new ArrayList<>();
		content.add(new TextContent(message));
		parts.add(new Part.TextPart(UUID.randomUUID().toString(), Instant.now(), message));
		for (AgentFile file : files) {
			Part.FilePart part = AttachedFiles.part(file);
			parts.add(part);
			content.add(AttachedFiles.content(fileId -> file.getFile().toData(), part));
		}
		conversation.add(new UserMessage(UUID.randomUUID().toString(), Instant.now(), content));
		log.startTurn().setUserParts(parts);
	}
}
