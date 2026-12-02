/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.execution;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import com.top_logic.ai.core.agent.AgentLoop;
import com.top_logic.ai.core.agent.AgentParams;
import com.top_logic.ai.core.agent.ExecutionMode;
import com.top_logic.ai.core.agent.PermissionDecision;
import com.top_logic.ai.core.agent.RunCancellationBinding;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.agent.approval.ApprovalRequest;
import com.top_logic.ai.core.agent.approval.ApprovalResult;
import com.top_logic.ai.core.agent.approval.UserInteractionStore;
import com.top_logic.ai.core.agent.event.AgentEvent;
import com.top_logic.ai.core.agent.event.AgentEventListener;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.InteractionRequest;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.message.ContentPart;
import com.top_logic.ai.core.message.Conversation;
import com.top_logic.ai.core.message.TextContent;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.UserMessage;
import com.top_logic.ai.core.provider.ScriptedModel;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedModel.Script;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.core.tools.ToolStubs;
import com.top_logic.ai.core.tools.interaction.DelegationTool;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;

/**
 * A recorded run on a thread of its own, whose model calls one write tool that needs an approval and
 * then writes its answer.
 *
 * <p>
 * The test thread plays the person: it waits for the run to ask, answers, and reads what the run did.
 * The run is recorded through {@link AgentRunner}, so it has an execution, a cancel observer and the
 * rows of its requests, as a run of every entry point has. A test that must exclude the observer
 * starts the run on an execution of its own ({@link #startUnobserved(AgentExecution, ApprovalCallback)}).
 * </p>
 */
public final class WaitingRun implements AutoCloseable {

	/** The write tool the model calls. */
	public static final String TOOL = "createInvoice";

	/** The reason the security context gives for the approval. */
	public static final String REASON = "Creates an invoice.";

	/** The tool of the lead that delegates the work, in a run started by {@link #startDelegating}. */
	public static final String DELEGATION = "delegate_to_worker";

	private final CancellationToken _token = new CancellationToken();

	private final AtomicInteger _toolCalls = new AtomicInteger();

	private final List<AgentEvent> _events = new CopyOnWriteArrayList<>();

	private final CompletableFuture<AgentRunner.RecordedRun> _result = new CompletableFuture<>();

	private final ScriptedModel _model;

	private final Thread _thread;

	private WaitingRun(AgentSession session, AgentExecution execution, ApprovalCallback approval,
			AgentEventListener listener, boolean delegating) {
		_model = new ScriptedModel(Script.of(List.of(
			Reply.of(List.<ContentPart> of(new ToolCall("call-1", TOOL, "{\"amount\":500}"))),
			Reply.of(List.<ContentPart> of(new TextContent("Done."))))));
		ToolCatalog tools = new ToolCatalog();
		tools.register(ToolStubs.builder(TOOL).mode(ToolMode.DATA_WRITE).execute((args, context) -> {
			_toolCalls.incrementAndGet();
			return ToolResult.of("Invoice created.");
		}).build());
		tools.freeze();
		AgentLoop worker = new AgentLoop(params(), _model, tools);
		AgentLoop loop = delegating ? delegatingTo(worker) : worker;
		ToolContext context = new ToolContext(approvingSecurity(), approval, TransactionScope.NOOP, _token);
		AgentEventListener recording = event -> {
			_events.add(event);
			if (listener != null) {
				listener.onEvent(event);
			}
		};
		_thread = new Thread(() -> {
			try {
				ThreadContext.inSystemContext(WaitingRun.class, () -> {
					Conversation conversation = new Conversation();
					conversation.add(new UserMessage("u1", Instant.now(),
						List.<ContentPart> of(new TextContent("Create the invoice."))));
					if (execution == null) {
						_result.complete(AgentRunner.run(loop, "worker", conversation, context, recording,
							new ConversationLog(), session, null));
					} else {
						context.executionHandle().set(execution);
						_result.complete(new AgentRunner.RecordedRun(null, null,
							loop.run(conversation, context, recording), execution));
					}
				});
			} catch (Throwable ex) {
				_result.completeExceptionally(ex);
			}
		}, "WaitingRun");
		_thread.setDaemon(true);
	}

	/**
	 * Starts a run recorded under the given session.
	 *
	 * @param approval
	 *        What the run asks for its approval.
	 * @param listener
	 *        Hears every event of the run on its thread; may be <code>null</code>.
	 */
	public static WaitingRun start(AgentSession session, ApprovalCallback approval, AgentEventListener listener) {
		WaitingRun run = new WaitingRun(session, null, approval, listener, false);
		run._thread.start();
		return run;
	}

	/**
	 * Starts a run recorded under the given session whose lead delegates the work synchronously
	 * ({@link DelegationTool}): the write tool and its approval belong to the delegate, which runs on
	 * an execution of its own, the child of the execution of the lead.
	 *
	 * <p>
	 * {@link #events()} are the events of the lead; {@link #toolCalls()} counts the calls of the
	 * delegate.
	 * </p>
	 *
	 * @param approval
	 *        What the delegate asks for its approval.
	 */
	public static WaitingRun startDelegating(AgentSession session, ApprovalCallback approval) {
		WaitingRun run = new WaitingRun(session, null, approval, null, true);
		run._thread.start();
		return run;
	}

	private static AgentParams params() {
		return new AgentParams("test-model", "You are a test assistant.", AgentParams.DEFAULT_MAX_TURNS,
			AgentParams.DEFAULT_MAX_OUTPUT_TOKENS);
	}

	/** A lead that hands the work to the given delegate and then answers. */
	private static AgentLoop delegatingTo(AgentLoop worker) {
		ScriptedModel lead = new ScriptedModel(Script.of(List.of(
			Reply.of(List.<ContentPart> of(
				new ToolCall("call-delegate", DELEGATION, "{\"task\":\"Create the invoice.\"}"))),
			Reply.of(List.<ContentPart> of(new TextContent("The worker did it."))))));
		ToolCatalog tools = new ToolCatalog();
		tools.register(new DelegationTool(DELEGATION, "Creates invoices.", "worker", "lead",
			(name, security) -> worker));
		tools.freeze();
		return new AgentLoop(params(), lead, tools);
	}

	/**
	 * Starts a run on the given recorded execution, without the recording of {@link AgentRunner}.
	 *
	 * <p>
	 * The run has no observer: nothing reads its stored requests while it waits, so an answer that is
	 * stored without the delivery to the wait of this node reaches the run only when its wait ends.
	 * </p>
	 *
	 * @param approval
	 *        What the run asks for its approval.
	 */
	public static WaitingRun startUnobserved(AgentExecution execution, ApprovalCallback approval) {
		WaitingRun run = new WaitingRun(null, execution, approval, null, false);
		run._thread.start();
		return run;
	}

	/** How often the write tool ran. */
	public int toolCalls() {
		return _toolCalls.get();
	}

	/** The model of the run, with every request it received. */
	public ScriptedModel model() {
		return _model;
	}

	/** The events of the run so far. */
	public List<AgentEvent> events() {
		return new ArrayList<>(_events);
	}

	/** The events of the given type so far. */
	public <E extends AgentEvent> List<E> events(Class<E> type) {
		List<E> result = new ArrayList<>();
		for (AgentEvent event : _events) {
			if (type.isInstance(event)) {
				result.add(type.cast(event));
			}
		}
		return result;
	}

	/** The id of the approval the run announced, once it did. */
	public String awaitAnnouncedApproval(Duration within) throws InterruptedException, TimeoutException {
		long deadline = System.currentTimeMillis() + within.toMillis();
		while (System.currentTimeMillis() < deadline) {
			List<AgentEvent.ApprovalRequired> announced = events(AgentEvent.ApprovalRequired.class);
			if (!announced.isEmpty()) {
				return announced.get(0).approvalRequestId();
			}
			if (_result.isDone()) {
				break;
			}
			Thread.sleep(20);
		}
		throw new TimeoutException("The run announced no approval.");
	}

	/** Whether the run has ended. */
	public boolean isDone() {
		return _result.isDone();
	}

	/** The run, once it ended within the given time. */
	public AgentRunner.RecordedRun await(Duration within)
			throws InterruptedException, ExecutionException, TimeoutException {
		return _result.get(within.toMillis(), TimeUnit.MILLISECONDS);
	}

	/** Stops the run, if it still waits, and waits for its thread. */
	@Override
	public void close() throws InterruptedException {
		_token.cancel();
		_thread.join(TimeUnit.SECONDS.toMillis(10));
	}

	/**
	 * Whether the given request is stored and pending for the given person, read on a thread of its
	 * own, as another request of the application reads it.
	 */
	public static boolean isPendingFor(Person responder, String requestId) {
		return pendingIdsFor(responder).contains(requestId);
	}

	/**
	 * The ids of the requests stored and pending for the given person, read on a thread of its own,
	 * as another request of the application reads them.
	 */
	public static Set<String> pendingIdsFor(Person responder) {
		CompletableFuture<Set<String>> result = new CompletableFuture<>();
		Thread reader = new Thread(() -> {
			try {
				ThreadContext.inSystemContext(WaitingRun.class, () -> {
					HistoryUtils.updateSessionRevision();
					Set<String> ids = new HashSet<>();
					for (InteractionRequest row : AgentExecutionStore.getInstance().pendingInteractionsFor(responder)) {
						ids.add(row.getRequestId());
					}
					result.complete(ids);
				});
			} catch (Throwable ex) {
				result.completeExceptionally(ex);
			}
		}, "WaitingRun-reader");
		reader.start();
		try {
			return result.get(10, TimeUnit.SECONDS);
		} catch (Exception ex) {
			throw new AssertionError("Could not read the stored requests.", ex);
		}
	}

	/** The stored requests of the given run, read at the current state of the database. */
	public static List<InteractionRequest> rowsOf(AgentExecution execution) {
		HistoryUtils.updateSessionRevision();
		List<InteractionRequest> rows = new ArrayList<>();
		for (TLObject obj : MetaElementUtil.getAllInstancesOf(
				TlAiExecutionFactory.getInteractionRequestType(), TLObject.class)) {
			InteractionRequest row = (InteractionRequest) obj;
			if (execution.equals(row.getExecution())) {
				rows.add(row);
			}
		}
		return rows;
	}

	/** The first stored request of the given run, once it is stored within the given time. */
	public static InteractionRequest awaitRowOf(AgentExecution execution, Duration within)
			throws InterruptedException {
		long deadline = System.currentTimeMillis() + within.toMillis();
		while (System.currentTimeMillis() < deadline) {
			List<InteractionRequest> rows = rowsOf(execution);
			if (!rows.isEmpty()) {
				return rows.get(0);
			}
			Thread.sleep(20);
		}
		throw new AssertionError("The run stored no request.");
	}

	/** The stored request with the given id, read at the current state of the database. */
	public static InteractionRequest rowById(String requestId) {
		HistoryUtils.updateSessionRevision();
		for (TLObject obj : MetaElementUtil.getAllInstancesOf(
				TlAiExecutionFactory.getInteractionRequestType(), TLObject.class)) {
			InteractionRequest row = (InteractionRequest) obj;
			if (requestId.equals(row.getRequestId())) {
				return row;
			}
		}
		return null;
	}

	/** A security context that lets every tool run, and asks for an approval of {@link #TOOL}. */
	private static SecurityContext approvingSecurity() {
		return new SecurityContext() {
			@Override
			public boolean hasToolPermission(Tool tool) {
				return true;
			}

			@Override
			public ExecutionMode executionMode() {
				return ExecutionMode.DEVELOPMENT;
			}

			@Override
			public PermissionDecision checkApproval(Tool tool, ToolCall toolCall) {
				return TOOL.equals(tool.name())
					? new PermissionDecision.NeedsApproval(REASON, toolCall)
					: new PermissionDecision.Allowed();
			}
		};
	}

	/**
	 * An approval that waits in the given store until a person answers it from another thread, as the
	 * approval of a chat run does.
	 */
	public static ApprovalCallback waitingIn(UserInteractionStore store, Duration timeout) {
		return new ApprovalCallback() {
			@Override
			public ApprovalResult requestApproval(ApprovalRequest request) {
				try (ApprovalWait wait = open(request)) {
					return wait.await();
				}
			}

			@Override
			public ApprovalWait open(ApprovalRequest request) {
				CompletableFuture<String> answer = store.registerApproval(request);
				return new ApprovalWait() {
					@Override
					public ApprovalResult await() {
						try {
							String response = RunCancellationBinding.await(answer, timeout.toMillis(),
								TimeUnit.MILLISECONDS);
							if ("APPROVED".equals(response)) {
								return new ApprovalResult.Approved();
							}
							return new ApprovalResult.Rejected(response);
						} catch (TimeoutException | ExecutionException | java.util.concurrent.CancellationException ex) {
							return new ApprovalResult.TimedOut();
						} catch (InterruptedException ex) {
							Thread.currentThread().interrupt();
							return new ApprovalResult.TimedOut();
						}
					}

					@Override
					public void close() {
						store.discardApproval(request.approvalRequestId());
					}
				};
			}
		};
	}
}
