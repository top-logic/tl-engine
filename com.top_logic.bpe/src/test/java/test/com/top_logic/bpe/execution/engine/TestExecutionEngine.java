/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.bpe.execution.engine;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.stream.Stream;

import junit.framework.Test;

import test.com.top_logic.basic.AssertNoErrorLogListener;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.RunningModuleSystemSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.util.sched.TestingScheduler;
import test.com.top_logic.util.sched.model.TaskTestUtil;

import com.top_logic.base.administration.MaintenanceWindowManager;
import com.top_logic.base.mail.MailSenderService;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.thread.DryRun;
import com.top_logic.basic.thread.DryRun.SkippedCall;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadLocalBinding;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.bpe.bpml.display.ConfigurableCondition;
import com.top_logic.bpe.bpml.display.SequenceFlowRule;
import com.top_logic.bpe.bpml.model.BoundaryEvent;
import com.top_logic.bpe.bpml.model.Collaboration;
import com.top_logic.bpe.bpml.model.Edge;
import com.top_logic.bpe.bpml.model.Event;
import com.top_logic.bpe.bpml.model.EventDefinition;
import com.top_logic.bpe.bpml.model.ExclusiveGateway;
import com.top_logic.bpe.bpml.model.FlowSource;
import com.top_logic.bpe.bpml.model.IntermediateCatchEvent;
import com.top_logic.bpe.bpml.model.IntermediateThrowEvent;
import com.top_logic.bpe.bpml.model.ManualTask;
import com.top_logic.bpe.bpml.model.MessageFlow;
import com.top_logic.bpe.bpml.model.Node;
import com.top_logic.bpe.bpml.model.Participant;
import com.top_logic.bpe.bpml.model.Process;
import com.top_logic.bpe.bpml.model.SequenceFlow;
import com.top_logic.bpe.bpml.model.ServiceTask;
import com.top_logic.bpe.bpml.model.StartEvent;
import com.top_logic.bpe.bpml.model.Task;
import com.top_logic.bpe.bpml.model.TimerEventDefinition;
import com.top_logic.bpe.bpml.model.TlBpeBpmlFactory;
import com.top_logic.bpe.execution.engine.Decision;
import com.top_logic.bpe.execution.engine.ExecutionEngine;
import com.top_logic.bpe.execution.engine.GuiEngine;
import com.top_logic.bpe.execution.engine.ProcessTimerTask;
import com.top_logic.bpe.execution.model.ExecutionState;
import com.top_logic.bpe.execution.model.ProcessExecution;
import com.top_logic.bpe.execution.model.TlBpeExecutionFactory;
import com.top_logic.bpe.execution.model.Token;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.WrapperFactory;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.parser.ParseException;
import com.top_logic.model.search.expr.parser.SearchExpressionParser;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.persistency.attribute.expr.ExprStorageMapping;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;
import com.top_logic.util.sched.task.result.TaskResult;
import com.top_logic.util.sched.task.result.TaskResult.ResultType;
import com.top_logic.util.sched.task.schedule.SchedulingAlgorithm;

/**
 * Test for {@link ExecutionEngine} as a service bound to the lifetime of the knowledge base.
 */
@SuppressWarnings("javadoc")
public class TestExecutionEngine extends BasicTestCase {

	private static final String PROCESS_EXECUTION = "tl.bpe.execution:ProcessExecution";

	private static final String GATEWAY_OPEN = "open";

	private static final long TIMEOUT = 10_000;

	/** Safety interval that does not elapse during a test. */
	private static final long LONG_INTERVAL = TimeUnit.HOURS.toMillis(1);

	private static final long DAY = TimeUnit.DAYS.toMillis(1);

	private static int _taskCount;

	private TestingScheduler _scheduler;

	@Override
	protected void tearDown() throws Exception {
		if (_scheduler != null) {
			_scheduler.stopAndJoin(TIMEOUT);
		}
		inTransaction(() -> {
			List.copyOf(ExecutionEngine.getInstance().getAllExecutions()).forEach(TLObject::tDelete);
			return null;
		});
		super.tearDown();
	}

	public void testActiveExecutionsAfterKnowledgeBaseRestart() throws Exception {
		ExecutionEngine engine = ExecutionEngine.getInstance();

		ProcessExecution running = createExecution(ExecutionState.runningClassifier());
		ProcessExecution finished = createExecution(ExecutionState.finishedClassifier());

		Collection<ProcessExecution> before = engine.getAllExecutions();
		assertTrue(before.contains(running));
		assertFalse(before.contains(finished));

		ModuleUtil.INSTANCE.restart(PersistencyLayer.Module.INSTANCE, null);

		ExecutionEngine restartedEngine = ExecutionEngine.getInstance();
		assertNotSame("The engine must restart with the knowledge base.", engine, restartedEngine);
		assertFalse("The engine of the stopped knowledge base must be shut down.", engine.isStarted());
		assertTrue(restartedEngine.isStarted());

		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		TLObject reloadedRunning = WrapperFactory.getWrapper(kb.resolveObjectKey(running.tId()));
		TLObject reloadedFinished = WrapperFactory.getWrapper(kb.resolveObjectKey(finished.tId()));
		assertNotNull(reloadedRunning);
		assertSame(TLModelUtil.findType(ModelService.getApplicationModel(), PROCESS_EXECUTION),
			reloadedRunning.tType());

		Collection<ProcessExecution> after = restartedEngine.getAllExecutions();
		assertTrue(after.contains(reloadedRunning));
		assertFalse(after.contains(reloadedFinished));
	}

	/** A timer at a start event fires at its date. */
	public void testTimerAtStartEvent() {
		ProcessTimerTask<?> task = startTimerTask(LONG_INTERVAL);
		ProcessExecution execution = createExecution(startEvent(300));
		Date expiration = expiration(execution);
		waitForFinished(execution);
		assertFalse("Not before the date.", finishDate(execution).before(expiration));
		waitForNext(task, SchedulingAlgorithm.NO_SCHEDULE);
		assertEquals(ResultType.SUCCESS, lastResult(task));
		assertEquals("Exactly one start.", 1, _scheduler.getStartedTasks());
	}

	/** A timer at a boundary event fires at its date and cancels the task. */
	public void testTimerAtBoundaryEvent() {
		startTimerTask(LONG_INTERVAL);
		ProcessExecution execution = createExecution(boundaryEvent(300));
		Date expiration = expiration(execution);
		waitForFinished(execution);
		assertFalse("Not before the date.", finishDate(execution).before(expiration));
		assertEquals("The task is cancelled.", Set.of(),
			inSystemContext(() -> Set.copyOf(execution.getActiveTokens())));
	}

	/**
	 * A timer expires at its date, not only after it: Otherwise, a run started at the date would have
	 * no effect.
	 */
	public void testDueDate() {
		ProcessExecution execution = createExecution(startEvent(DAY));
		inSystemContext(() -> {
			Token token = execution.getActiveTokens().iterator().next();
			Date date = new Date(token.tCreationDate().getTime() + DAY);
			assertEquals(date, ExecutionEngine.getDueDate(token));
			assertTrue(ExecutionEngine.isDue(token, date));
			assertFalse(ExecutionEngine.isDue(token, new Date(date.getTime() - 1)));
			return null;
		});
		ProcessExecution waiting = createExecution(gateway(GATEWAY_OPEN));
		inSystemContext(() -> {
			Token token = waiting.getActiveTokens().iterator().next();
			assertEquals(token.tCreationDate(), ExecutionEngine.getDueDate(token));
			return null;
		});
	}

	/**
	 * A timer that starts in an existing process is noticed, although the task only observes the
	 * process and not its tokens.
	 */
	public void testNewTokenInExistingProcess() {
		ProcessTimerTask<?> task = startTimerTask(LONG_INTERVAL);
		ProcessExecution execution = createExecution(manualTask());
		ProcessExecution other = createExecution(startEvent(2 * DAY));
		waitForNext(task, expiration(other).getTime());

		Node timer = startEvent(DAY);
		inTransaction(() -> {
			addToken(execution, timer);
			return null;
		});
		waitForNext(task, expiration(execution).getTime());
		assertEquals(0, _scheduler.getStartedTasks());
	}

	/** Among several timers of a process, the one that expires first determines the date. */
	public void testSeveralTimers() {
		ProcessExecution execution = createExecution(startEvent(DAY));
		Date first = expiration(execution);
		Node later = startEvent(2 * DAY);
		inTransaction(() -> {
			addToken(execution, later);
			return null;
		});
		ProcessTimerTask<?> task = startTimerTask(LONG_INTERVAL);
		waitForNext(task, first.getTime());
	}

	/** Like {@link #testNewTokenInExistingProcess()} for a step of a user. */
	public void testNewTimerAfterStep() {
		ProcessTimerTask<?> task = startTimerTask(LONG_INTERVAL);
		ProcessExecution other = createExecution(startEvent(2 * DAY));
		waitForNext(task, expiration(other).getTime());

		Node first = manualTask();
		Edge edge = connect(first, boundaryEvent(DAY));
		ProcessExecution execution = createExecution(first);
		waitUntilIdle();
		inTransaction(() -> {
			Token token = execution.getActiveTokens().iterator().next();
			ExecutionEngine.getInstance().execute(token, List.of(edge), null);
			return null;
		});
		waitForNext(task, expiration(execution).getTime());
	}

	/** A timer in the middle of the flow fires at its date. */
	public void testIntermediateTimer() {
		startTimerTask(LONG_INTERVAL);
		ProcessExecution execution = createExecution(before(catchEvent(timer(300L)), endEvent()));
		Date expiration = expiration(execution);
		waitForFinished(execution);
		assertFalse("Not before the date.", finishDate(execution).before(expiration));
	}

	/** A user can complete a task that is followed by a timer. */
	public void testIntermediateTimerAfterTask() {
		startTimerTask(LONG_INTERVAL);
		Node task = before(manualTask(), before(catchEvent(timer(100L)), endEvent()));
		ProcessExecution execution = createExecution(task);

		finishTask(execution);
		waitForFinished(execution);
	}

	/** An event that throws nothing the engine knows is passed. */
	public void testThrowEventWithoutMessage() {
		for (Supplier<EventDefinition> definition : List.<Supplier<EventDefinition>> of(
			() -> null,
			() -> TlBpeBpmlFactory.getInstance().createSignalEventDefinition())) {

			ProcessExecution execution = createExecution(before(throwEvent(definition), endEvent()));
			update(execution);
			assertTrue(isFinished(execution));

			ProcessExecution afterTask =
				createExecution(before(manualTask(), before(throwEvent(definition), endEvent())));
			finishTask(afterTask);
			assertTrue(isFinished(afterTask));
		}
	}

	/** A message to a pool without a process is sent, but nobody receives it. */
	public void testMessageToBlackBoxPool() {
		Node event = before(throwEvent(() -> TlBpeBpmlFactory.getInstance().createMessageEventDefinition()),
			endEvent());
		ProcessExecution execution = createExecution(before(manualTask(), event));
		inTransaction(() -> {
			TlBpeBpmlFactory factory = TlBpeBpmlFactory.getInstance();
			Participant pool = factory.createParticipant();
			MessageFlow flow = factory.createMessageFlow();
			flow.setSource((FlowSource) event);
			flow.setTarget(pool);
			Collaboration workflow = factory.createCollaboration();
			workflow.addParticipant(pool);
			workflow.addMessageFlow(flow);
			execution.setCollaboration(workflow);
			return null;
		});
		finishTask(execution);
		assertTrue(isFinished(execution));
	}

	/** An event without a trigger only affects its own branch of the process. */
	public void testBranchWithoutTrigger() throws InterruptedException {
		checkDefectiveBranch(catchEvent(() -> TlBpeBpmlFactory.getInstance().createMessageEventDefinition()));
		checkDefectiveBranch(
			catchEvent(() -> TlBpeBpmlFactory.getInstance().createConditionalEventDefinition()));
		checkDefectiveBranch(catchEvent(() -> null));
	}

	/** Like {@link #testBranchWithoutTrigger()} for a message that has no receiver. */
	public void testBranchWithoutMessageFlow() throws InterruptedException {
		checkDefectiveBranch(throwEvent(() -> TlBpeBpmlFactory.getInstance().createMessageEventDefinition()));
	}

	/** Like {@link #testBranchWithoutTrigger()} for a timer that never expires. */
	public void testBranchWithTimerWithoutDelay() throws InterruptedException {
		checkDefectiveBranch(catchEvent(timer(null)));
	}

	/**
	 * The given event is reached by an automatic step: The problem is reported once, and the parallel
	 * branch of the process continues.
	 */
	private void checkDefectiveBranch(Node event) throws InterruptedException {
		String name = "Defect" + _taskCount;
		Node waiting = manualTask();
		inTransaction(() -> {
			event.setName(name);
			return null;
		});
		Node fork = before(parallelGateway(), before(event, endEvent()));
		connect(fork, before(catchEvent(timer(50L)), before(waiting, endEvent())));
		Node start = before(startEventWithoutTimer(), fork);

		CollectingLogListener log = errorLog();
		try {
			ProcessTimerTask<?> task = startTimerTask(100);
			ProcessExecution execution = createExecution(start);
			waitFor("The other branch continues.", () -> isActive(execution, waiting));
			assertTrue("The token waits.", isActive(execution, event));
			assertNull("Not processed again.", inSystemContext(() -> {
				Token token =
					execution.getActiveTokens().stream().filter(t -> t.getNode() == event).findFirst().get();
				return ExecutionEngine.getDueDate(token);
			}));

			// Neither a run of the task nor an update of the process reports the problem again.
			ProcessExecution driver = createExecution(gateway("never"));
			int started = _scheduler.getStartedTasks();
			waitFor("Several runs.", () -> _scheduler.getStartedTasks() > started + 2);
			update(execution);
			waitUntilIdle();
			assertEquals(ResultType.SUCCESS, lastResult(task));
			assertFalse(isFinished(driver));
			assertSingleError(log, execution, name);

			finishTask(execution);
			assertTrue(isFinished(execution));
		} finally {
			log.deactivate();
			_scheduler.stopAndJoin(TIMEOUT);
			_scheduler = null;
		}
	}

	/** A timer without a delay at the boundary of a task does not prevent working on the task. */
	public void testBoundaryTimerWithoutDelay() {
		Node task = boundaryEvent(null);
		Node first = before(manualTask(), before(task, endEvent()));
		inTransaction(() -> {
			((Task) task).getBoundaryEvents().iterator().next().setName("DefectBoundary");
			return null;
		});
		CollectingLogListener log = errorLog();
		try {
			ProcessExecution execution = createExecution(first);
			finishTask(execution);
			assertTrue(isActive(execution, task));
			update(execution);
			assertSingleError(log, execution, "DefectBoundary");

			finishTask(execution);
			assertTrue(isFinished(execution));
		} finally {
			log.deactivate();
		}
	}

	/** The timer of a task that directly follows a parallel gateway starts with the task. */
	public void testBoundaryTimerAfterParallelGateway() {
		startTimerTask(LONG_INTERVAL);
		Node waiting = manualTask();
		Node task = boundaryEvent(300);
		Node fork = before(parallelGateway(), waiting);
		connect(fork, task);
		ProcessExecution execution = createExecution(before(startEventWithoutTimer(), fork));
		waitFor("The fork is passed.", () -> isActive(execution, task));
		assertTrue(isActive(execution, waiting));
		assertTrue("The timer runs.", isActive(execution, boundaryEventOf(task)));
		waitForFinished(execution);
	}

	/** The timer of a task starts, when the process is moved to the task by a script. */
	public void testBoundaryTimerAfterForcedTransition() throws ParseException {
		Node task = boundaryEvent(DAY);
		Node other = boundaryEvent(DAY);
		ProcessExecution execution = createExecution(before(manualTask(), endEvent()));

		forceTransition(execution, task);
		assertActiveNodes(execution, task, boundaryEventOf(task));

		// Of several tokens, the one of the task is moved, not the one of its timer.
		for (int n = 0; n < 5; n++) {
			forceTransition(execution, other);
			update(execution);
			assertActiveNodes(execution, other, boundaryEventOf(other));

			forceTransition(execution, task);
			update(execution);
			assertActiveNodes(execution, task, boundaryEventOf(task));
		}
	}

	/**
	 * A task that leads back to itself: The timer of the first pass ends with the pass, the one of the
	 * next pass starts with the new entry.
	 */
	public void testTaskLeadingToItself() throws ParseException {
		Node task = boundaryEvent(DAY);
		connect(task, task);
		ProcessExecution byUser = createExecution(task);
		checkNextPass(byUser, task, () -> finishTask(byUser));
		checkNextPass(byUser, task, () -> finishTask(byUser));

		ProcessExecution byScript = createExecution(task);
		forceTransition(byScript, task);
		assertActiveNodes(byScript, withBoundaryEvents(task));
	}

	/** Like {@link #testTaskLeadingToItself()} with a parallel gateway on the way. */
	public void testTaskLeadingToItselfThroughParallelGateway() {
		Node task = boundaryEvent(DAY);
		Node waiting = manualTask();
		Node fork = before(parallelGateway(), task);
		connect(task, fork);
		ProcessExecution execution = createExecution(task);
		checkNextPass(execution, task, () -> finishTask(execution));

		connect(fork, waiting);
		ProcessExecution withBranch = createExecution(task);
		checkNextPass(withBranch, task, () -> finishTask(withBranch), waiting);
	}

	/** A timer at the boundary of a task that leads back to the task ends the pass it belongs to. */
	public void testBoundaryTimerLeadingToItsTask() {
		Node task = manualTask();
		connect(boundaryTimer(task, 0, true), task);
		checkTimerRestartsTask(task);
	}

	/** Like {@link #testBoundaryTimerLeadingToItsTask()} with a parallel gateway on the way. */
	public void testBoundaryTimerLeadingToItsTaskThroughParallelGateway() {
		Node task = manualTask();
		Node waiting = manualTask();
		Node fork = before(parallelGateway(), task);
		connect(fork, waiting);
		connect(boundaryTimer(task, 0, true), fork);
		checkTimerRestartsTask(task, waiting);
	}

	/** Lets the timer of the given task expire once. */
	private static void checkTimerRestartsTask(Node task, Node... others) {
		ProcessExecution execution = createExecution(task);
		// The timer of the new pass is not stored during the update, so it does not expire in it.
		checkNextPass(execution, task, () -> update(execution), others);
	}

	/** A timer that does not cancel its task starts a second pass beside the first one. */
	public void testBoundaryTimerWithoutCancel() {
		Node task = manualTask();
		connect(boundaryTimer(task, 0, false), task);
		ProcessExecution execution = createExecution(task);
		Token first = activeToken(execution, task);
		update(execution);
		assertActiveNodes(execution, task, task, boundaryEventOf(task));
		assertTrue(isActive(execution, first));

		// The timer belongs to the second pass.
		inTransaction(() -> {
			ExecutionEngine.move(execution, first, manualTask());
			return null;
		});
		assertTrue(isActive(execution, boundaryEventOf(task)));
	}

	/** Leaving a task at an event that is no timer ends the pass the event belongs to. */
	public void testOtherBoundaryEventLeadingToItsTask() {
		Node task = taskWithBoundaryEvents();
		Node message = inTransaction(() -> {
			BoundaryEvent event = TlBpeBpmlFactory.getInstance().createBoundaryEvent();
			event.setDefinition(TlBpeBpmlFactory.getInstance().createMessageEventDefinition());
			event.setCancelActivity(true);
			event.setAttachedTo((Task) task);
			return event;
		});
		Edge edge = connect(message, task);
		ProcessExecution execution = createExecution(task);
		checkNextPass(execution, task, () -> inTransaction(() -> {
			ExecutionEngine.getInstance().execute(activeToken(execution, message), List.of(edge), null);
			return null;
		}));
	}

	/** Of two passes of a task in parallel branches, a timer only ends its own one. */
	public void testBoundaryTimerWithParallelPasses() {
		Node task = manualTask();
		Node afterTimer = manualTask();
		connect(boundaryTimer(task, DAY, true), afterTimer);
		Node fork = before(parallelGateway(), before(serviceTask("p -> null"), task));
		connect(fork, before(serviceTask("p -> null"), task));
		ProcessExecution execution = createExecution(before(startEventWithoutTimer(), fork));
		update(execution);
		Node event = boundaryEventOf(task);
		assertActiveNodes(execution, task, task, event, event);

		Token timer = activeToken(execution, event);
		Token own = inSystemContext(() -> execution.getActiveTokens().stream()
			.filter(t -> t.getNode() == task && Set.copyOf(t.getPrevious()).equals(Set.copyOf(timer.getPrevious())))
			.findFirst().get());
		inTransaction(() -> {
			ExecutionEngine.move(execution, timer, afterTimer);
			return null;
		});
		assertActiveNodes(execution, task, event, afterTimer);
		assertFalse(isActive(execution, own));
	}

	/**
	 * Checks that after the given step, exactly the given task with its boundary events (and the other
	 * given nodes) are active, all with tokens created by the step.
	 */
	private static void checkNextPass(ProcessExecution execution, Node task, Runnable step, Node... others) {
		Set<Token> before = inSystemContext(() -> Set.copyOf(execution.getActiveTokens()));
		step.run();
		assertActiveNodes(execution,
			Stream.concat(Stream.of(withBoundaryEvents(task)), Stream.of(others)).toArray(Node[]::new));
		inSystemContext(() -> {
			for (Token token : before) {
				assertFalse("Token of the first pass.", execution.getActiveTokens().contains(token));
				assertNotNull(token.getFinishDate());
			}
			return null;
		});
	}

	private static Token activeToken(ProcessExecution execution, Node node) {
		return inSystemContext(
			() -> execution.getActiveTokens().stream().filter(t -> t.getNode() == node).findFirst().get());
	}

	private static boolean isActive(ProcessExecution execution, Token token) {
		return inSystemContext(() -> execution.getActiveTokens().contains(token)).booleanValue();
	}

	/** Adds a timer without an outgoing edge to the boundary of the given task. */
	private static Node boundaryTimer(Node task, long delay, boolean cancelActivity) {
		return inTransaction(() -> {
			BoundaryEvent result = TlBpeBpmlFactory.getInstance().createBoundaryEvent();
			result.setDefinition(timer(delay).get());
			result.setCancelActivity(cancelActivity);
			result.setAttachedTo((Task) task);
			return result;
		});
	}

	/** Each way to a task creates a token for each of its boundary events. */
	public void testBoundaryEventsOnEachWay() {
		Node afterStep = taskWithBoundaryEvents();
		ProcessExecution byUser = createExecution(before(manualTask(), afterStep));
		finishTask(byUser);
		assertActiveNodes(byUser, withBoundaryEvents(afterStep));

		Node afterStart = taskWithBoundaryEvents();
		ProcessExecution byStart = createExecution(before(startEventWithoutTimer(), afterStart));
		update(byStart);
		assertActiveNodes(byStart, withBoundaryEvents(afterStart));

		Node afterGateway = taskWithBoundaryEvents();
		Node gateway = inTransaction(() -> TlBpeBpmlFactory.getInstance().createExclusiveGateway());
		connect(gateway, afterGateway);
		inTransaction(() -> {
			((ExclusiveGateway) gateway).setDefaultFlow((SequenceFlow) gateway.getOutgoing().iterator().next());
			return null;
		});
		ProcessExecution byGateway = createExecution(gateway);
		update(byGateway);
		assertActiveNodes(byGateway, withBoundaryEvents(afterGateway));

		Node afterFork = taskWithBoundaryEvents();
		ProcessExecution byFork =
			createExecution(before(startEventWithoutTimer(), before(parallelGateway(), afterFork)));
		update(byFork);
		assertActiveNodes(byFork, withBoundaryEvents(afterFork));
	}

	/** A parallel gateway without an outgoing edge ends its branch like every other node. */
	public void testParallelGatewayAtTheEnd() {
		ProcessExecution execution = createExecution(before(startEventWithoutTimer(), parallelGateway()));
		update(execution);
		assertActiveNodes(execution);
	}

	/**
	 * When one branch reaches the end of the process, the tokens of the others are not processed any
	 * more, whichever is processed first.
	 */
	public void testNoStepAfterEndEvent() {
		Node fork = before(parallelGateway(), endEvent());
		for (int n = 0; n < 5; n++) {
			// Fails, if it is executed in a finished process.
			connect(fork, before(serviceTask("p -> if($p.get(`tl.bpe.execution:ProcessExecution#executionState`)"
				+ " != `tl.bpe.execution:ExecutionState#RUNNING`, throw('Executed after the end.'))"), manualTask()));
		}
		Node start = before(startEventWithoutTimer(), fork);
		for (int n = 0; n < 5; n++) {
			ProcessExecution execution = createExecution(start);
			update(execution);
			assertTrue(isFinished(execution));
			assertActiveNodes(execution);
			update(execution);
			assertActiveNodes(execution);
		}
	}

	/** A user must not send a process to an event at which it can never continue. */
	public void testChoosingEventWithoutTrigger() {
		checkRefused(catchEvent(() -> TlBpeBpmlFactory.getInstance().createMessageEventDefinition()));
		checkRefused(throwEvent(() -> TlBpeBpmlFactory.getInstance().createMessageEventDefinition()));
	}

	private void checkRefused(Node event) {
		inTransaction(() -> {
			event.setName("Refused");
			return null;
		});
		Node task = before(manualTask(), before(event, endEvent()));
		ProcessExecution execution = createExecution(task);
		inSystemContext(() -> {
			Decision decision = decision(execution);
			assertTrue(decision.isBlocked());
			assertContains("Refused", Resources.getInstance().getString(decision.getErrors().get(0)));
			return null;
		});
		try {
			finishTask(execution);
			fail("Must be refused.");
		} catch (TopLogicException ex) {
			assertContains("Refused", Resources.getInstance().getString(ex.getErrorKey()));
		}
		assertTrue("The process stays where it is.", isActive(execution, task));
		assertFalse(isActive(execution, event));
	}

	/** A process that cannot be continued does not affect the others. */
	public void testDefectiveProcess() {
		ProcessExecution withoutDelay = createExecution(startEvent(null));
		ProcessExecution failing = createExecution(failingServiceTask());
		ProcessExecution ok1 = createExecution(startEvent(0));
		ProcessTimerTask<?> task = startTimerTask(LONG_INTERVAL);
		waitForFinished(ok1);
		waitUntilIdle();
		assertEquals(ResultType.FAILURE, lastResult(task));

		ProcessExecution ok2 = createExecution(startEvent(100));
		waitForFinished(ok2);
		assertFalse(isFinished(withoutDelay));
		assertFalse(isFinished(failing));
	}

	/** A waiting gateway goes on after a change of data that is not observed. */
	public void testWaitingGateway() {
		Collaboration data = inTransaction(() -> TlBpeBpmlFactory.getInstance().createCollaboration());
		ProcessExecution execution = createExecution(gateway(GATEWAY_OPEN));
		startTimerTask(100);
		waitFor("Several checks.", () -> _scheduler.getStartedTasks() > 2);
		assertFalse(isFinished(execution));

		inTransaction(() -> {
			data.setName(GATEWAY_OPEN);
			return null;
		});
		waitForFinished(execution);
	}

	/** A timer that expires while the task is inactive fires after the activation. */
	public void testTimerWhileInactive() {
		ProcessTimerTask<?> task = startTimerTask(LONG_INTERVAL);
		waitForNext(task, SchedulingAlgorithm.NO_SCHEDULE);
		inSystemContext(() -> {
			_scheduler.deactivate(task);
			return null;
		});
		ProcessExecution execution = createExecution(startEvent(50));
		waitForExpiration(execution);
		assertFalse(isFinished(execution));

		inSystemContext(() -> {
			_scheduler.activate(task);
			return null;
		});
		waitForFinished(execution);
	}

	/**
	 * Timers that expire while the {@link ExecutionEngine} is stopped fire when it is started again.
	 */
	public void testTimerWhileEngineIsStopped() throws Exception {
		ProcessTimerTask<?> task = startTimerTask(LONG_INTERVAL);
		ProcessExecution known = createExecution(startEvent(DAY));
		waitForNext(task, expiration(known).getTime());

		ProcessExecution execution;
		ModuleUtil.INSTANCE.shutDown(ExecutionEngine.Module.INSTANCE);
		try {
			execution = createExecution(startEvent(50));
			waitForExpiration(execution);
			assertFalse(isFinished(execution));
		} finally {
			ModuleUtil.INSTANCE.startUp(ExecutionEngine.Module.INSTANCE);
		}
		waitForFinished(execution);
		waitForNext(task, expiration(known).getTime());
	}

	/** A run without an {@link ExecutionEngine} does nothing, but is successful. */
	public void testRunWithStoppedEngine() throws Exception {
		ExecutionEngine engine = ExecutionEngine.getInstance();
		ProcessTimerTask<?> task = startTimerTask(100);
		waitForNext(task, SchedulingAlgorithm.NO_SCHEDULE);

		ProcessExecution execution;
		ModuleUtil.INSTANCE.shutDown(ExecutionEngine.Module.INSTANCE);
		try {
			AssertNoErrorLogListener listener = new AssertNoErrorLogListener(false);
			try {
				execution = createExecution(startEvent(0));
				inSystemContext(() -> {
					_scheduler.startTask(task);
					return null;
				});
				waitFor("Run without an engine.", () -> lastResult(task) == ResultType.SUCCESS);
				assertFalse(isFinished(execution));
				listener.assertNoErrorLogged("A stopped engine is not an error:");
			} finally {
				listener.deactivate();
			}
			assertTrue("An engine obtained before the shutdown completes its run.",
				inSystemContext(() -> engine.getAllExecutions()).contains(execution));
		} finally {
			ModuleUtil.INSTANCE.startUp(ExecutionEngine.Module.INSTANCE);
		}
		waitForFinished(execution);
	}

	/**
	 * In a dry run, the process goes on, but the mail of a send task is only recorded.
	 */
	public void testSendTaskInDryRun() {
		DryRun dryRun = new DryRun();
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		try (ThreadLocalBinding<DryRun>.Handle handle = DryRun.bind(dryRun);
				Transaction tx = kb.beginTransaction()) {
			Token token = TlBpeExecutionFactory.getInstance().createToken();
			token.setNode(TlBpeBpmlFactory.getInstance().createSendTask());
			ProcessExecution execution = TlBpeExecutionFactory.getInstance().createProcessExecution();
			execution.setExecutionState(ExecutionState.runningClassifier());
			execution.addAllToken(token);
			execution.setActiveTokens(Set.of(token));

			ExecutionEngine.getInstance().update(execution);

			assertEquals("The send task is completed.", Set.of(), Set.copyOf(execution.getActiveTokens()));
		}
		assertEquals(List.of(new SkippedCall(MailSenderService.SEND_OPERATION, false, List.of())),
			dryRun.getSkippedCalls());
	}

	/**
	 * The timer events are processed by one node of the cluster. Otherwise, each node would send the
	 * mails of the process steps.
	 */
	public void testTimerTaskRunsOnceInCluster() {
		ProcessTimerTask<?> task = createTimerTask();
		assertFalse(task.isNodeLocal());
		assertTrue(task.isPersistent());
		assertFalse(task.isPositionRemembered());
	}

	private static ProcessTimerTask<?> createTimerTask() {
		ProcessTimerTask.Config<?> config = TypedConfiguration.newConfigItem(ProcessTimerTask.Config.class);
		config.setName("ProcessTimerTask" + _taskCount++);
		return (ProcessTimerTask<?>) TaskTestUtil.createInstance(config);
	}

	private ProcessTimerTask<?> startTimerTask(long safetyInterval) {
		ProcessTimerTask<?> result = createTimerTask();
		inSystemContext(() -> {
			_scheduler = TestingScheduler.createAndStartScheduler(TestingScheduler
				.createSchedulerConfiguration("Scheduler[" + getName() + "]", safetyInterval, TIMEOUT, 1000, 4));
			return null;
		});
		awaitThreadInitialized();
		inSystemContext(() -> {
			// Attaches the task immediately, so that it has a log.
			_scheduler.addTask(result);
			return null;
		});
		assertNotNull(result.getLog());
		return result;
	}

	private void awaitThreadInitialized() {
		try {
			_scheduler.awaitThreadInitialized(TIMEOUT);
		} catch (InterruptedException ex) {
			throw new RuntimeException(ex);
		}
	}

	/** A start event with a timer, followed by an end event. */
	private static Node startEvent(long delay) {
		return startEvent(Long.valueOf(delay));
	}

	private static Node startEvent(Long delay) {
		return beforeEnd(() -> {
			StartEvent result = TlBpeBpmlFactory.getInstance().createStartEvent();
			result.setDefinition(timer(delay).get());
			return result;
		});
	}

	/** A task of a user with a timer at its boundary that leads to an end event. */
	private static Node boundaryEvent(long delay) {
		return boundaryEvent(Long.valueOf(delay));
	}

	private static Node boundaryEvent(Long delay) {
		ManualTask task = (ManualTask) manualTask();
		beforeEnd(() -> {
			BoundaryEvent result = TlBpeBpmlFactory.getInstance().createBoundaryEvent();
			result.setDefinition(timer(delay).get());
			result.setCancelActivity(true);
			result.setAttachedTo(task);
			return result;
		});
		return task;
	}

	/** A task of a user with two timers and a message at its boundary. */
	private static Node taskWithBoundaryEvents() {
		Node task = boundaryEvent(DAY);
		inTransaction(() -> {
			for (EventDefinition definition : List.of(timer(2 * DAY).get(),
				TlBpeBpmlFactory.getInstance().createMessageEventDefinition())) {
				BoundaryEvent event = TlBpeBpmlFactory.getInstance().createBoundaryEvent();
				event.setDefinition(definition);
				event.setAttachedTo((Task) task);
			}
			return null;
		});
		return task;
	}

	private static Node boundaryEventOf(Node task) {
		return inSystemContext(() -> ((Task) task).getBoundaryEvents().iterator().next());
	}

	private static Node[] withBoundaryEvents(Node task) {
		return inSystemContext(() -> Stream.concat(Stream.of(task), ((Task) task).getBoundaryEvents().stream())
			.toArray(Node[]::new));
	}

	/** Checks that there is exactly one active token for each given occurrence of a node. */
	private static void assertActiveNodes(ProcessExecution execution, Node... nodes) {
		List<Node> active =
			inSystemContext(() -> execution.getActiveTokens().stream().<Node> map(Token::getNode).toList());
		assertEquals(active.toString(), nodes.length, active.size());
		assertEquals(Set.copyOf(List.of(nodes)), Set.copyOf(active));
	}

	private static void forceTransition(ProcessExecution execution, Node task) throws ParseException {
		QueryExecutor script =
			QueryExecutor.compile(new SearchExpressionParser(new StringReader("e -> n -> forceTransition($e, $n)")).expr());
		script.disableSecurity();
		inTransaction(() -> {
			assertEquals(Boolean.TRUE, script.execute(execution, task));
			return null;
		});
	}

	private static CollectingLogListener errorLog() {
		return new CollectingLogListener(AssertNoErrorLogListener.ERROR_AND_ABOVE, true);
	}

	private static void assertSingleError(CollectingLogListener log, ProcessExecution execution, String node) {
		List<String> errors = log.getLogEntries().stream().map(LogEntry::getMessage).toList();
		assertEquals(errors.toString(), 1, errors.size());
		assertContains(node, errors.get(0));
		assertContains(inSystemContext(execution::toString), errors.get(0));
	}

	private static boolean isActive(ProcessExecution execution, Node node) {
		return inSystemContext(() -> execution.getActiveTokens().stream().anyMatch(t -> t.getNode() == node))
			.booleanValue();
	}

	private static void update(ProcessExecution execution) {
		inTransaction(() -> {
			ExecutionEngine.getInstance().update(execution);
			return null;
		});
	}

	/** The only choice of a user for the only task of the given process. */
	private static Decision decision(ProcessExecution execution) {
		Token token = execution.getUserRelevantTokens().iterator().next();
		List<Decision> result = GuiEngine.getInstance().getDecisions(token);
		assertEquals(1, result.size());
		return result.get(0);
	}

	private static void finishTask(ProcessExecution execution) {
		inTransaction(() -> {
			decision(execution).execute(null);
			return null;
		});
	}

	/** Connects the given nodes and returns the first one. */
	private static Node before(Node node, Node next) {
		connect(node, next);
		return node;
	}

	private static Node endEvent() {
		return inTransaction(() -> TlBpeBpmlFactory.getInstance().createEndEvent());
	}

	private static Node startEventWithoutTimer() {
		return inTransaction(() -> TlBpeBpmlFactory.getInstance().createStartEvent());
	}

	private static Node parallelGateway() {
		return inTransaction(() -> TlBpeBpmlFactory.getInstance().createParallelGateway());
	}

	private static Node catchEvent(Supplier<EventDefinition> definition) {
		return inTransaction(() -> {
			IntermediateCatchEvent result = TlBpeBpmlFactory.getInstance().createIntermediateCatchEvent();
			result.setDefinition(definition.get());
			return result;
		});
	}

	private static Node throwEvent(Supplier<EventDefinition> definition) {
		return inTransaction(() -> {
			IntermediateThrowEvent result = TlBpeBpmlFactory.getInstance().createIntermediateThrowEvent();
			result.setDefinition(definition.get());
			return result;
		});
	}

	private static Node manualTask() {
		return inTransaction(() -> TlBpeBpmlFactory.getInstance().createManualTask());
	}

	/** A gateway that is open, when there is a workflow with the given name. */
	private static Node gateway(String workflow) {
		Node result = beforeEnd(() -> TlBpeBpmlFactory.getInstance().createExclusiveGateway());
		inTransaction(() -> {
			SequenceFlow flow = (SequenceFlow) result.getOutgoing().iterator().next();
			flow.setRule(rule("p -> m -> all(`tl.bpe.bpml:Collaboration`)"
				+ ".filter(c -> $c.get(`tl.bpe.bpml:Collaboration#name`) == '" + workflow + "').size() > 0"));
			return null;
		});
		return result;
	}

	private static SequenceFlowRule rule(String script) {
		try {
			ConfigurableCondition.Config<?> condition =
				TypedConfiguration.newConfigItem(ConfigurableCondition.Config.class);
			PropertyDescriptor property = condition.descriptor().getProperty(ConfigurableCondition.Config.CONDITION);
			condition.update(property,
				property.getValueProvider().getValue(ConfigurableCondition.Config.CONDITION, script));
			SequenceFlowRule result = TypedConfiguration.newConfigItem(SequenceFlowRule.class);
			result.getRuleConditions().add(condition);
			return result;
		} catch (ConfigurationException ex) {
			throw new AssertionError(ex);
		}
	}

	private static Node failingServiceTask() {
		return before(serviceTask("p -> throw('Expected in test.')"), endEvent());
	}

	private static Node serviceTask(String action) {
		return inTransaction(() -> {
			ServiceTask result = TlBpeBpmlFactory.getInstance().createServiceTask();
			result.setAction(ExprStorageMapping.INSTANCE.getBusinessObject(action));
			return result;
		});
	}

	private static Supplier<EventDefinition> timer(Long delay) {
		return () -> {
			TimerEventDefinition result = TlBpeBpmlFactory.getInstance().createTimerEventDefinition();
			result.setDelayInMillis(delay);
			return result;
		};
	}

	private static Node beforeEnd(Supplier<Node> node) {
		Node result = inTransaction(node);
		connect(result, inTransaction(() -> TlBpeBpmlFactory.getInstance().createEndEvent()));
		return result;
	}

	private static Edge connect(Node source, Node target) {
		return inTransaction(() -> {
			SequenceFlow result = TlBpeBpmlFactory.getInstance().createSequenceFlow();
			result.setSource(source);
			result.setTarget(target);
			return result;
		});
	}

	/** A process with an active token at the given node, and at the events at its boundary. */
	private static ProcessExecution createExecution(Node node) {
		return inTransaction(() -> {
			ProcessExecution result = TlBpeExecutionFactory.getInstance().createProcessExecution();
			result.setExecutionState(ExecutionState.runningClassifier());
			// Provides the default operation of the steps.
			Process process = TlBpeBpmlFactory.getInstance().createProcess();
			TlBpeBpmlFactory.getInstance().createParticipant().setProcess(process);
			result.setProcess(process);
			addToken(result, node);
			if (node instanceof Task task) {
				task.getBoundaryEvents().forEach(event -> addToken(result, event));
			}
			return result;
		});
	}

	private static void addToken(ProcessExecution execution, Node node) {
		Token token = TlBpeExecutionFactory.getInstance().createToken();
		token.setNode(node);
		execution.addAllToken(token);
		execution.addActiveToken(token);
	}

	/** The date of the only timer in the given process. */
	private static Date expiration(ProcessExecution execution) {
		return inSystemContext(() -> {
			for (Token token : execution.getActiveTokens()) {
				if (token.getNode() instanceof Event event
					&& event.getDefinition() instanceof TimerEventDefinition timer) {
					return new Date(token.tCreationDate().getTime() + timer.getDelayInMillis());
				}
			}
			throw new AssertionError("No timer.");
		});
	}

	private static void waitForExpiration(ProcessExecution execution) {
		Date expiration = expiration(execution);
		waitFor("Expiration.", () -> System.currentTimeMillis() > expiration.getTime() + 50);
	}

	private static boolean isFinished(ProcessExecution execution) {
		return inSystemContext(
			() -> execution.getExecutionState() == ExecutionState.finishedClassifier()).booleanValue();
	}

	private static void waitForFinished(ProcessExecution execution) {
		waitFor("End of the process.", () -> isFinished(execution));
	}

	/** The date of the completion of the first token of the given process. */
	private static Date finishDate(ProcessExecution execution) {
		return inSystemContext(() -> execution.getAllTokens().stream().map(Token::getFinishDate)
			.filter(Objects::nonNull).min(Comparator.naturalOrder()).get());
	}

	private static ResultType lastResult(ProcessTimerTask<?> task) {
		return inSystemContext(() -> {
			TaskResult result = task.getLog().getLastResult();
			return result == null ? null : result.getResultType();
		});
	}

	private static void waitForNext(ProcessTimerTask<?> task, long date) {
		waitFor("Next date.", () -> task.getNextShed() == date);
	}

	private void waitUntilIdle() {
		waitFor("No running task.", () -> _scheduler.getNumRunningTasks() == 0);
	}

	private static void waitFor(String message, BooleanSupplier condition) {
		long timeout = System.currentTimeMillis() + TIMEOUT;
		while (!condition.getAsBoolean()) {
			if (System.currentTimeMillis() > timeout) {
				fail("Timeout: " + message);
			}
			try {
				Thread.sleep(10);
			} catch (InterruptedException ex) {
				// Continue waiting, the condition decides.
			}
		}
	}

	private static <T> T inSystemContext(Supplier<T> computation) {
		List<T> result = new ArrayList<>();
		ThreadContext.inSystemContext(TestExecutionEngine.class, () -> {
			PersistencyLayer.getKnowledgeBase().getHistoryManager().updateSessionRevision();
			result.add(computation.get());
		});
		return result.get(0);
	}

	private static <T> T inTransaction(Supplier<T> change) {
		return inSystemContext(() -> {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				T result = change.get();
				tx.commit();
				return result;
			}
		});
	}

	private static ProcessExecution createExecution(TLClassifier state) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		try (Transaction tx = kb.beginTransaction()) {
			ProcessExecution result = TlBpeExecutionFactory.getInstance().createProcessExecution();
			result.setExecutionState(state);
			tx.commit();
			return result;
		}
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(RunningModuleSystemSetup.setup(TestExecutionEngine.class),
				ExecutionEngine.Module.INSTANCE, MaintenanceWindowManager.Module.INSTANCE));
	}

}
