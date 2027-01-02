/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.bpe.execution.engine;

import static com.top_logic.model.search.expr.I18NConstants.*;
import static com.top_logic.model.security.I18NConstants.DELETE_PERMISSION_DENIED__OBJECT;
import static test.com.top_logic.bpe.execution.engine.TestStepRoleRules.*;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.bpe.bpml.BPMLDefinitions;
import com.top_logic.bpe.bpml.model.Collaboration;
import com.top_logic.bpe.bpml.model.ManualTask;
import com.top_logic.bpe.bpml.model.Process;
import com.top_logic.bpe.bpml.model.StartEvent;
import com.top_logic.bpe.execution.engine.GuiEngine;
import com.top_logic.bpe.execution.engine.I18NConstants;
import com.top_logic.bpe.execution.engine.ProcessExecutions;
import com.top_logic.bpe.execution.model.ExecutionState;
import com.top_logic.bpe.execution.model.ProcessExecution;
import com.top_logic.bpe.execution.model.Token;
import com.top_logic.bpe.execution.script.ProcessFunctions;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLObject;
import com.top_logic.model.impl.TransientModelFactory;
import com.top_logic.model.search.expr.parser.ParseException;
import com.top_logic.model.search.expr.parser.SearchExpressionParser;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.error.TopLogicException;

/**
 * Test that TL-Script executed with security moves a process execution only as the user interface
 * allows it ({@link ProcessFunctions#executeTransition}, {@link ProcessFunctions#forceTransition}), and that the state the engine
 * owns cannot be written through secured access.
 *
 * <p>
 * The workflow is the fixture of {@link TestStepRoleRules}: the actors of its task
 * <code>Write</code> are the members of a group and hold the role {@link TestStepRoleRules#WRITER_ROLE}
 * on the execution, the actor of <code>Review</code> is the reviewer of the process object. Both
 * roles are granted Read and Write on the process type by the test configuration
 * <code>TestStepRoles-test.config.xml</code>.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestStepSecurity extends BasicTestCase {

	private static final String NOTE = MODULE + ":" + CASE + "#note";

	private static final String EXECUTE_TRANSITION = "t -> n -> executeTransition($t, $n)";

	private static final String REACHABLE_NODES = "t -> reachableNodes($t)";

	private static final String FORCE_TRANSITION = "e -> n -> forceTransition($e, $n)";

	private static int _count;

	private Collaboration _workflow;

	private Group _authors;

	private StartEvent _start;

	private ManualTask _review;

	private Person _author;

	private Person _reviewer;

	private Person _other;

	private final List<ProcessExecution> _executions = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_count++;
		_author = createPerson("security.author" + _count + ".");
		_reviewer = createPerson("security.reviewer" + _count + ".");
		_other = createPerson("security.other" + _count + ".");

		BinaryData fixture = BinaryDataFactory.createBinaryData(TestStepRoleRules.class, FIXTURE);
		_workflow = inTx(() -> {
			Collaboration result = BPMLDefinitions.importCollaboration(fixture);
			result.setName("Step security " + _count);

			_authors = Group.createGroup("testStepRoles.securityAuthors" + _count);
			_authors.addMember(_author);
			lane(result, "Lane_Author").addActorGroup(_authors);
			lane(result, "Lane_Reviewer")
				.setActorRule(script("e -> $e.get(`" + MODULE + ":" + CASE + "#" + REVIEWER + "`)"));

			((ManualTask) node(result, "Write")).addActorRole(role(WRITER_ROLE));
			((ManualTask) node(result, "Review")).addActorRole(role(REVIEWER_ROLE));
			for (Process process : result.getProcesses()) {
				process.getParticipant().setModelType(caseType());
			}

			BPMLDefinitions.release(result);
			return result;
		});
		_start = (StartEvent) node(_workflow, "Start");
		_review = (ManualTask) node(_workflow, "Review");
		refresh();
	}

	@Override
	protected void tearDown() throws Exception {
		inTx(() -> {
			for (ProcessExecution execution : _executions) {
				execution.tDelete();
			}
			_workflow.tDelete();
			_authors.tDelete();
			return null;
		});
		_executions.clear();
		refresh();
		super.tearDown();
	}

	public void testExecuteTransitionByActor() {
		Token write = start();
		ProcessExecution execution = write.getProcessExecution();

		assertEquals(Boolean.TRUE, as(_author, () -> secured(EXECUTE_TRANSITION, write, _review)));
		assertFalse(write.getActive());
		assertEquals(_review, activeToken(execution).getNode());
	}

	public void testExecuteTransitionByNonActorDenied() {
		Token write = start();

		assertDenied(I18NConstants.ERROR_NOT_ACTOR__TASK,
			() -> as(_other, () -> secured(EXECUTE_TRANSITION, write, _review)));
		assertTrue("Nothing changed.", write.getActive());
	}

	public void testExecuteTransitionOnFinishedTokenDenied() {
		Token write = start();
		Token review = finish(_author, write);
		assertNotNull(review);

		assertDenied(I18NConstants.ERROR_TASK_NOT_ACTIVE__TASK,
			() -> as(_author, () -> secured(EXECUTE_TRANSITION, write, _review)));
		assertTrue("Nothing changed.", review.getActive());
	}

	/**
	 * The nodes of a workflow are delivered to a user who may see them, and to a script without
	 * security.
	 */
	public void testReachableNodesAreFiltered() {
		Token write = start();
		Person root = PersonManager.getManager().getRoot();

		assertEquals(set(_review), as(root, () -> secured(REACHABLE_NODES, write)));
		assertFalse(as(_author, () -> DiscoverRight.isDiscoverable(_review)));
		assertEquals(set(), as(_author, () -> secured(REACHABLE_NODES, write)));
		assertEquals(set(_review), as(_author, () -> unsecured(REACHABLE_NODES, write)));
	}

	public void testForceTransitionByNonAdministratorDenied() {
		Token write = start();
		ProcessExecution execution = write.getProcessExecution();

		assertDenied(I18NConstants.ERROR_FORCE_TRANSITION_NOT_ALLOWED__EXECUTION,
			() -> as(_author, () -> secured(FORCE_TRANSITION, execution, _review)));
		assertTrue("Nothing changed.", write.getActive());
	}

	public void testForceTransitionByAdministrator() {
		Token write = start();
		ProcessExecution execution = write.getProcessExecution();
		Person root = PersonManager.getManager().getRoot();

		assertEquals(Boolean.TRUE, as(root, () -> secured(FORCE_TRANSITION, execution, _review)));
		assertFalse(write.getActive());
		assertEquals(_review, activeToken(execution).getNode());
	}

	public void testUnsecuredTransitions() {
		Token write = start();
		ProcessExecution execution = write.getProcessExecution();

		assertEquals(Boolean.TRUE, as(_other, () -> unsecured(EXECUTE_TRANSITION, write, _review)));
		Token review = activeToken(execution);
		assertEquals(_review, review.getNode());

		assertEquals(Boolean.TRUE, as(_other, () -> unsecured(FORCE_TRANSITION, execution, _review)));
		assertFalse(review.getActive());
		assertEquals(_review, activeToken(execution).getNode());
	}

	/**
	 * An actor of the active step writes the process object, but not the state the engine owns;
	 * after the step is finished, the actor no longer writes the process object.
	 */
	public void testEngineStateProtected() {
		Token write = start();
		ProcessExecution execution = write.getProcessExecution();

		as(_author, () -> secured("e -> $e.set(`" + NOTE + "`, \"written\")", execution));
		assertEquals("written", execution.tValueByName("note"));

		String writeDenied = WRITE_PERMISSION_DENIED__OBJECT_ATTRIBUTE.getKey();
		assertDenied(writeDenied, () -> as(_author,
			() -> secured("e -> $e.set(`tl.bpe.execution:ProcessExecution#executionState`, "
				+ "`tl.bpe.execution:ExecutionState#FINISHED`)", execution)));
		assertEquals(ExecutionState.runningClassifier(), execution.getExecutionState());

		assertDenied(writeDenied, () -> as(_author,
			() -> secured("e -> $e.set(`tl.bpe.execution:ProcessExecution#activeTokens`, [])", execution)));
		assertTrue(write.getActive());

		// The token is written through its execution, only the engine-owned attributes are withheld.
		ModelAccessRights rights = ModelAccessRights.getInstance();
		assertTrue(as(_author, () -> rights.isAllowed(_author, write, SimpleBoundCommandGroup.WRITE)));
		assertFalse(as(_author, () -> rights.isAllowed(_author, write, write.tType().getPart(Token.NODE_ATTR),
			SimpleBoundCommandGroup.WRITE)));
		assertDenied(writeDenied, () -> as(_author,
			() -> secured("t -> n -> $t.set(`tl.bpe.execution:Token#node`, $n)", write, _review)));
		assertEquals(node(_workflow, "Write"), write.getNode());

		assertFalse(as(_author, () -> rights.isAllowed(_author, write, SimpleBoundCommandGroup.DELETE)));
		assertDenied(DELETE_PERMISSION_DENIED__OBJECT.getKey(),
			() -> as(_author, () -> secured("t -> $t.delete()", write)));
		assertTrue(write.tValid());

		finish(_author, write);
		assertDenied(writeDenied, () -> as(_author, () -> secured("e -> $e.set(`" + NOTE + "`, \"again\")", execution)));
		assertEquals("written", execution.tValueByName("note"));
	}

	/**
	 * The person who started a process with a start event not requiring a review completes its
	 * first task in the start dialog, also without being an actor of the task.
	 */
	public void testStarterMayFinishFirstTask() {
		Token write = start();
		leaveAuthors(_author);
		assertFalse(GuiEngine.getInstance().isActor(_author, write));

		assertTrue(ProcessExecutions.mayFinish(_author, write));
		assertNull(ProcessExecutions.finishRefusal(_author, write));
		assertEquals(Boolean.TRUE, as(_author, () -> secured(EXECUTE_TRANSITION, write, _review)));
		assertFalse(write.getActive());
	}

	/**
	 * With a start event requiring a review, the first task is left to its actors: the person who
	 * started the process may not complete it without being an actor of it.
	 */
	public void testStarterOfReviewedStartRefused() {
		inTx(() -> {
			_start.setRequireReview(true);
			return null;
		});
		Token write = start();
		leaveAuthors(_author);
		inTx(() -> {
			_authors.addMember(_other);
			return null;
		});

		assertFalse(ProcessExecutions.mayFinish(_author, write));
		assertEquals(I18NConstants.ERROR_NOT_ACTOR__TASK.fill(null).plain(),
			ProcessExecutions.finishRefusal(_author, write).plain());
		assertDenied(I18NConstants.ERROR_NOT_ACTOR__TASK,
			() -> as(_author, () -> secured(EXECUTE_TRANSITION, write, _review)));
		assertTrue("Nothing changed.", write.getActive());

		assertTrue(ProcessExecutions.mayFinish(_other, write));
		assertNull(ProcessExecutions.finishRefusal(_other, write));
		assertEquals(Boolean.TRUE, as(_other, () -> secured(EXECUTE_TRANSITION, write, _review)));
		assertFalse(write.getActive());
	}

	private void leaveAuthors(Person person) {
		inTx(() -> {
			_authors.removeMember(person);
			return null;
		});
	}

	private Token start() {
		TLObject draft = TransientModelFactory.createTransientObject(caseType());
		draft.tUpdateByName(REVIEWER, _reviewer);
		return as(_author, () -> {
			ProcessExecution execution = inTx(() -> ProcessExecutions.start(_start, draft, _author));
			_executions.add(execution);
			Token result = ProcessExecutions.startTask(execution);
			assertNotNull(result);
			return result;
		});
	}

	private static Token activeToken(ProcessExecution execution) {
		assertEquals(1, execution.getActiveTokens().size());
		return execution.getActiveTokens().iterator().next();
	}

	/**
	 * Executes the given script with security in a transaction of its own.
	 */
	private static Object secured(String source, Object... args) {
		return execute(compile(source), args);
	}

	/**
	 * Executes the given script without security in a transaction of its own.
	 */
	private static Object unsecured(String source, Object... args) {
		QueryExecutor executor = compile(source);
		executor.disableSecurity();
		return execute(executor, args);
	}

	private static Object execute(QueryExecutor executor, Object... args) {
		return inTx(() -> executor.execute(args));
	}

	private static QueryExecutor compile(String source) {
		try {
			return QueryExecutor.compile(new SearchExpressionParser(new StringReader(source)).expr());
		} catch (ParseException ex) {
			throw new AssertionError(ex);
		}
	}

	/**
	 * Asserts that the given action fails with a {@link TopLogicException} reporting the given
	 * message.
	 */
	private static void assertDenied(ResKey1 expected, Runnable action) {
		assertDenied(expected.getKey(), action);
	}

	/**
	 * Asserts that the given action fails with a {@link TopLogicException} reporting the message
	 * with the given key.
	 */
	private static void assertDenied(String expectedKey, Runnable action) {
		assertEquals(expectedKey, denial(action).getErrorKey().getKey());
	}

	private static TopLogicException denial(Runnable action) {
		try {
			action.run();
		} catch (RuntimeException ex) {
			for (Throwable current = ex; current != null; current = current.getCause()) {
				if (current instanceof TopLogicException denial) {
					return denial;
				}
			}
			throw new AssertionError("Expected a denial, but got: " + ex, ex);
		}
		fail("Expected a denial, but the operation succeeded.");
		return null;
	}

	public static Test suite() {
		return TestStepRoleRules.suite(TestStepSecurity.class);
	}

}
