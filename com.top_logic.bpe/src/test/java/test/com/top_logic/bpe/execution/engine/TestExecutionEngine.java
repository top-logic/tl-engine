/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.bpe.execution.engine;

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
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.thread.DryRun;
import com.top_logic.basic.thread.DryRun.SkippedCall;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadLocalBinding;
import com.top_logic.bpe.bpml.display.ConfigurableCondition;
import com.top_logic.bpe.bpml.display.SequenceFlowRule;
import com.top_logic.bpe.bpml.model.BoundaryEvent;
import com.top_logic.bpe.bpml.model.Collaboration;
import com.top_logic.bpe.bpml.model.Edge;
import com.top_logic.bpe.bpml.model.Event;
import com.top_logic.bpe.bpml.model.ManualTask;
import com.top_logic.bpe.bpml.model.Node;
import com.top_logic.bpe.bpml.model.Process;
import com.top_logic.bpe.bpml.model.SequenceFlow;
import com.top_logic.bpe.bpml.model.ServiceTask;
import com.top_logic.bpe.bpml.model.StartEvent;
import com.top_logic.bpe.bpml.model.Task;
import com.top_logic.bpe.bpml.model.TimerEventDefinition;
import com.top_logic.bpe.bpml.model.TlBpeBpmlFactory;
import com.top_logic.bpe.execution.engine.ExecutionEngine;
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
import com.top_logic.model.search.persistency.attribute.expr.ExprStorageMapping;
import com.top_logic.model.util.TLModelUtil;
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
		ProcessExecution waiting = createExecution(gateway());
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
		ProcessExecution execution = createExecution(gateway());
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
			_scheduler.addTask(result);
			return null;
		});
		return result;
	}

	/** A start event with a timer, followed by an end event. */
	private static Node startEvent(long delay) {
		return startEvent(Long.valueOf(delay));
	}

	private static Node startEvent(Long delay) {
		return beforeEnd(() -> {
			StartEvent result = TlBpeBpmlFactory.getInstance().createStartEvent();
			result.setDefinition(timer(delay));
			return result;
		});
	}

	/** A task of a user with a timer at its boundary that leads to an end event. */
	private static Node boundaryEvent(long delay) {
		ManualTask task = (ManualTask) manualTask();
		beforeEnd(() -> {
			BoundaryEvent result = TlBpeBpmlFactory.getInstance().createBoundaryEvent();
			result.setDefinition(timer(Long.valueOf(delay)));
			result.setCancelActivity(true);
			result.setAttachedTo(task);
			return result;
		});
		return task;
	}

	private static Node manualTask() {
		return inTransaction(() -> TlBpeBpmlFactory.getInstance().createManualTask());
	}

	/** A gateway that is open, when there is a workflow with the name {@link #GATEWAY_OPEN}. */
	private static Node gateway() {
		Node result = beforeEnd(() -> TlBpeBpmlFactory.getInstance().createExclusiveGateway());
		inTransaction(() -> {
			SequenceFlow flow = (SequenceFlow) result.getOutgoing().iterator().next();
			flow.setRule(rule("p -> m -> all(`tl.bpe.bpml:Collaboration`)"
				+ ".filter(c -> $c.get(`tl.bpe.bpml:Collaboration#name`) == '" + GATEWAY_OPEN + "').size() > 0"));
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
		return beforeEnd(() -> {
			ServiceTask result = TlBpeBpmlFactory.getInstance().createServiceTask();
			result.setAction(ExprStorageMapping.INSTANCE.getBusinessObject("p -> throw('Expected in test.')"));
			return result;
		});
	}

	private static TimerEventDefinition timer(Long delay) {
		TimerEventDefinition result = TlBpeBpmlFactory.getInstance().createTimerEventDefinition();
		result.setDelayInMillis(delay);
		return result;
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
