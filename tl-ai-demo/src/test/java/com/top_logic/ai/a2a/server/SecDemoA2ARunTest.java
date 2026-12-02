/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.a2a.server;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;

import com.top_logic.ai.a2a.protocol.A2AJson;
import com.top_logic.ai.a2a.protocol.TaskState;
import com.top_logic.ai.demo.SecDemoPersonaTest;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TopLogicSecurityContext;
import com.top_logic.ai.core.execution.AgentEnvironment;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.session.ConversationLog;
import com.top_logic.ai.core.session.ConversationLogListener;
import com.top_logic.ai.core.tools.ToolExecutions;
import com.top_logic.ai.core.tools.registry.ScriptToolFactory;
import com.top_logic.ai.core.tools.registry.ScriptToolFactory.ScriptToolConfig;
import com.top_logic.ai.core.tools.task.TaskStore;
import com.top_logic.util.TLContextManager;

/**
 * The tool context of a run that another agent starts over the A2A endpoint, against the agent
 * security test bed.
 *
 * <p>
 * The calling agent answers the questions of the run, but it approves no tool call, and the person
 * of the account is not present. So the run is a background run: the tool groups the credential of
 * the caller grants bound its tools in addition to the roles of the account, also for an
 * administrator; a credential that names no groups (an API key) leaves the roles as the only bound.
 * The {@code <background-allowlist>} does not apply. The run stays attended for questions, and
 * {@code allow-writes} of the served agent only narrows.
 * </p>
 *
 * <p>
 * The test bed's policy keeps {@code data.write} and {@code egress} off its allowlist, which these
 * tests use to show that it does not bound an A2A run. {@code Anna} holds {@code data.write} and
 * {@code script}. No persona holds {@code egress}, so the rows about {@code egress} use an
 * administrator, whom the roles bound in nothing.
 * </p>
 *
 * <p>
 * The class sits in the package of {@link AgentRunBackend} because the tool context of an A2A run
 * comes from its package-visible {@link AgentRunBackend#toolContext}, which is no API for
 * applications. The policy,
 * the personas and the tools come from the test bed of this module.
 * </p>
 */
public class SecDemoA2ARunTest extends SecDemoPersonaTest {

	/** In {@code interaction}, which every run may use. */
	private static final String ASK_USER_TOOL = "user-interaction.askUser";

	/** The tool groups of a credential for reading only. */
	private static final Set<String> READING = Set.of(ToolGroups.MODEL_READ, ToolGroups.DATA_READ);

	/** The tool groups of a credential for scripts that do not change data. */
	private static final Set<String> SCRIPTING = Set.of(ToolGroups.MODEL_READ, ToolGroups.DATA_READ, ToolGroups.SCRIPT);

	/** The tool groups of a credential for scripts that change data. */
	private static final Set<String> WRITING =
		Set.of(ToolGroups.MODEL_READ, ToolGroups.DATA_READ, ToolGroups.SCRIPT, ToolGroups.DATA_WRITE);

	/** How long the test waits for the question and for the answer. */
	private static final long WAIT_MILLIS = 10_000;

	/** A {@link ToolMode#READ} tool of {@code egress}. */
	private static final String EGRESS_READ_TOOL = "a2a.listAgents";

	/** A {@link ToolMode#EXTERNAL} tool of {@code egress}. */
	private static final String EGRESS_EXTERNAL_TOOL = "a2a.askAgent";

	/** An A2A run is a background run, and the calling agent can still answer its questions. */
	public void testAnA2ARunIsABackgroundRunThatMayAsk() {
		ToolContext run = a2aRun(actAs(ANNA), true);

		assertTrue("Nobody approves a tool call of an A2A run.", run.security().isBackgroundRun());
		assertTrue("The calling agent answers the questions of the run, so askUser must not be refused.",
			run.attended());
		assertNull("askUser is in interaction, which no ceiling withholds.",
			run.security().toolDenialReason(tool(ASK_USER_TOOL)));
	}

	/**
	 * A question of the run goes to the calling agent, and its answer is what {@code askUser}
	 * returns.
	 *
	 * <p>
	 * The question parks the thread of the run until the answer arrives. So it is asked on a second
	 * thread, in the person context of the account and with an {@link A2AInteractionStore} bound, as
	 * {@link AgentRunBackend} runs it.
	 * </p>
	 */
	public void testAQuestionOfTheRunGoesToTheCallingAgent() throws Exception {
		Person account = actAs(ANNA);
		ToolContext run = a2aRun(account, true);
		// A recorded run, as AgentRunBackend records one: a question is asked only when it can be
		// stored, addressed to the calling account.
		AgentExecutionStore store = AgentExecutionStore.getInstance();
		AgentSession session = store.createSession(SessionKind.BACKGROUND, account, "a2a-question");
		run.executionHandle().set(store.beginExecution(session, "a2a-question-" + System.nanoTime(), "albert",
			null, null, null));
		A2ATask task = new A2ATask("question-task", "question-context", "albert", ANNA);
		assertTrue("Precondition: the task is working.", task.moveTo(TaskState.WORKING, null));

		ExecutorService runThread = Executors.newSingleThreadExecutor();
		try {
			Future<String> answer = runThread.submit(
				() -> TLContextManager.<String, RuntimeException, RuntimeException> inPersonContext(account, () -> {
					try (AgentEnvironment env = AgentEnvironment.open(
						new ConversationLogListener(new ConversationLog()), new TaskStore(),
						new A2AInteractionStore(task, () -> {
							// Nothing to persist.
						}), Collections.synchronizedSet(new LinkedHashSet<>()), run.cancellationToken())) {
						return ToolExecutions.execute(tool(ASK_USER_TOOL),
							Map.of("question", "Which project is meant?", "header", "Clarify", "type", "text"), run)
							.text();
					}
				}));

			awaitState(task, TaskState.INPUT_REQUIRED);
			assertTrue("The waiting task must take the answer of the calling agent.", task.answer(
				A2AJson.textMessage(A2AJson.ROLE_USER, task.contextId(), task.id(), "Project Alpha")));
			String result = answer.get(WAIT_MILLIS, TimeUnit.MILLISECONDS);
			assertTrue("askUser must return the answer of the calling agent: " + result,
				result.contains("Project Alpha"));
		} finally {
			// Ends a question that is still parked when an assertion failed; no interrupt, which
			// could hit a database read.
			run.cancellationToken().cancel();
			runThread.shutdown();
		}
	}

	/** The credential is the only limit of an administrator account, so it must bound one. */
	public void testTheCredentialBoundsAnAdministrator() {
		Person administrator = administrator();
		assertNull("Precondition: the roles do not bound an administrator.",
			TopLogicSecurityContext.forRun(administrator, false)
				.toolDenialReason(tool(CLASSIFIED_WRITE_SCRIPT_TOOL)));

		assertRefusedByTheCredential(a2aRun(administrator, READING, true), CLASSIFIED_WRITE_SCRIPT_TOOL);
	}

	/**
	 * A write tool within the credential needs allow-writes="true" in addition.
	 *
	 * <p>
	 * With it, the gate admits the tool. A change that the tool saves still costs {@code data.write},
	 * which the credential does not grant.
	 * </p>
	 */
	public void testAWriteToolWithinTheCredentialFollowsAllowWrites() {
		Tool write = tool(SCRIPT_TOOL);
		assertTrue("Precondition: the tool changes the application.", write.mode().writesApplicationState());
		Set<String> scripting = Set.of(ToolGroups.MODEL_READ, ToolGroups.DATA_READ, ToolGroups.SCRIPT);

		ToolContext writes = a2aRun(actAs(ANNA), scripting, true);
		assertNull("The credential grants script and Anna holds it, so the gate admits the tool.",
			writes.security().toolDenialReason(write));
		List<TLObject> seeded = tickets();
		try {
			String refused = changeData(writes.security(), CREATE_TICKET, false);
			assertTrue("A change still needs data.write, which the credential does not grant: " + refused,
				refused.contains(ToolGroups.DATA_WRITE));
			assertEquals("Nothing may have been written.", seeded.size(), tickets().size());
		} finally {
			deleteTicketsBeyond(seeded);
		}

		ToolContext readOnly = a2aRun(actAs(ANNA), scripting, false);
		assertFalse("Without allow-writes, a served agent does not change the application.",
			readOnly.security().hasToolPermission(write));
		String reason = readOnly.security().toolDenialReason(write);
		assertNotNull("A refusal must state a reason.", reason);
		assertTrue("The reason must name the served agent's switch, not the credential: " + reason,
			reason.contains("asked by another agent"));
	}

	/**
	 * A READ or EXTERNAL tool of a group outside the credential is refused, whatever allow-writes
	 * says.
	 *
	 * <p>
	 * allow-writes only takes away the tools that change the application. A call to another agent
	 * changes nothing here, so without the credential as limit a served agent would call out with
	 * every grant of its account.
	 * </p>
	 */
	public void testAReadOrExternalToolOutsideTheCredentialIsRefused() {
		Person administrator = administrator();
		for (String toolName : new String[] { EGRESS_READ_TOOL, EGRESS_EXTERNAL_TOOL }) {
			assertNull("Precondition: the roles do not bound an administrator.",
				TopLogicSecurityContext.forRun(administrator, false).toolDenialReason(tool(toolName)));
			for (boolean allowWrites : new boolean[] { true, false }) {
				assertRefusedByTheCredential(a2aRun(administrator, READING, allowWrites), toolName);
			}
		}
	}

	/**
	 * A caller with an API key, which names no tool groups, gets what the roles of its account grant:
	 * the {@code <background-allowlist>} does not apply, allow-writes still does.
	 */
	public void testAnApiKeyCallerGetsTheRolesOfItsAccount() {
		ToolContext writes = a2aRun(actAs(ANNA), null, true);
		assertNull("Anna's roles grant data.write, and no allowlist bounds an A2A caller.",
			writes.security().toolDenialReason(tool(CLASSIFIED_WRITE_SCRIPT_TOOL)));
		assertNotNull("No role of Anna grants egress.",
			writes.security().toolDenialReason(tool(EGRESS_EXTERNAL_TOOL)));

		ToolContext readOnly = a2aRun(actAs(ANNA), null, false);
		assertFalse("allow-writes still takes the write tools away.",
			readOnly.security().hasToolPermission(tool(CLASSIFIED_WRITE_SCRIPT_TOOL)));
	}

	/**
	 * A credential without {@code data.write} gets no tool that writes data, although the served
	 * agent allows writes and the roles of the account grant {@code data.write}.
	 */
	public void testACredentialWithoutDataWriteGetsNoWriteTool() {
		ToolContext run =
			a2aRun(actAs(ANNA), Set.of(ToolGroups.MODEL_READ, ToolGroups.DATA_READ, ToolGroups.SCRIPT), true);

		String reason = run.security().toolDenialReason(tool(CLASSIFIED_WRITE_SCRIPT_TOOL));
		assertNotNull("A data.write tool must be refused to a credential without data.write.", reason);
		assertTrue("The refusal names the credential, not the allowlist: " + reason,
			reason.contains("credential"));

		List<TLObject> seeded = tickets();
		try {
			String refused = changeData(run.security(), CREATE_TICKET, false);
			assertTrue("A change costs data.write, which the credential does not grant: " + refused,
				refused.contains(ToolGroups.DATA_WRITE));
			assertEquals("Nothing may have been written.", seeded.size(), tickets().size());
		} finally {
			deleteTicketsBeyond(seeded);
		}
	}

	/**
	 * A credential with {@code script} and {@code data.write} lets the run change data, although the
	 * {@code <background-allowlist>} does not name {@code data.write}.
	 */
	public void testACredentialWithDataWriteChangesData() {
		ToolContext run = a2aRun(actAs(ANNA), Set.of(ToolGroups.SCRIPT, ToolGroups.DATA_WRITE), true);

		assertNull("The credential and Anna's roles grant data.write.",
			run.security().toolDenialReason(tool(CLASSIFIED_WRITE_SCRIPT_TOOL)));
		List<TLObject> seeded = tickets();
		try {
			String result = changeData(run.security(), CREATE_TICKET, false);
			assertFalse("The change must pass the capability check of data.write: " + result,
				result.contains("Permission denied"));
		} finally {
			deleteTicketsBeyond(seeded);
		}
	}

	/**
	 * A tool of a served agent with allow-writes="false" cannot change the application through a
	 * nested run either: the nested run has the rights of the A2A run.
	 *
	 * <p>
	 * The tool is a script tool that only reads, which the guard admits, and its script calls
	 * {@code changeData} with {@code aiCallTool}. The credential grants {@code script} and
	 * {@code data.write}, and the account is an administrator, whom the roles bound in nothing: only
	 * the guard can refuse the nested call.
	 * </p>
	 */
	public void testANestedRunKeepsTheLimitOfAllowWrites() throws Exception {
		Person administrator = administrator();
		Tool reading = readingScriptTool(nestedChangeData());
		ToolContext readOnly = a2aRun(administrator, WRITING, false);
		List<TLObject> seeded = tickets();
		try {
			String result = ToolExecutions.execute(reading, Map.of(), readOnly).text();

			assertTrue("The nested changeData must be refused for the switch of the served agent: "
				+ result, result.contains("asked by another agent"));
			assertEquals("Nothing may have been written.", seeded.size(), tickets().size());
		} finally {
			deleteTicketsBeyond(seeded);
		}
	}

	/**
	 * A nested run that the script of an A2A run starts has the credential of that run as its limit:
	 * it neither falls back to the {@code <background-allowlist>} nor to the roles of the account.
	 *
	 * <p>
	 * The credential grants {@code script} but not {@code data.write}, the served agent allows writes,
	 * and the account is an administrator, whom the roles bound in nothing. The nested
	 * {@code changeData} must still be refused its change, for the credential.
	 * </p>
	 */
	public void testANestedRunKeepsTheCredentialOfTheRun() throws Exception {
		Person administrator = administrator();
		Tool reading = readingScriptTool(nestedChangeData());
		ToolContext run = a2aRun(administrator, SCRIPTING, true);
		List<TLObject> seeded = tickets();
		try {
			String result = ToolExecutions.execute(reading, Map.of(), run).text();

			assertTrue("The nested changeData must be refused data.write, which the credential does not grant: "
				+ result, result.contains(ToolGroups.DATA_WRITE));
			assertTrue("The refusal must name the credential, not the allowlist: " + result,
				result.contains("credential of this client"));
			assertEquals("Nothing may have been written.", seeded.size(), tickets().size());
		} finally {
			deleteTicketsBeyond(seeded);
		}
	}

	/** A script that creates a ticket through a nested {@code changeData} call. */
	private static String nestedChangeData() {
		return "aiCallTool(\"" + SCRIPT_TOOL + "\", {\"script\": \""
			+ CREATE_TICKET.replace("\"", "\\\"") + "\"})";
	}

	/**
	 * A script tool that only reads, as an application configures one, with the given script.
	 */
	private static Tool readingScriptTool(String script) throws ConfigurationException {
		ScriptToolConfig tool = TypedConfiguration.newConfigItem(ScriptToolConfig.class);
		tool.setName("nestedChange");
		tool.setImplementation(ExprFormat.INSTANCE.getValue(ScriptToolConfig.IMPLEMENTATION, script));
		tool.update(tool.descriptor().getProperty(ScriptToolConfig.MODE), ToolMode.READ);
		ScriptToolFactory.Config factory = TypedConfiguration.newConfigItem(ScriptToolFactory.Config.class);
		factory.getTools().put(tool.getName(), tool);
		return new ScriptToolFactory(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, factory)
			.createTools().get(0);
	}

	/**
	 * The tool context that {@link AgentRunBackend} gives a run of the given account, which it builds
	 * in the context of that account.
	 */
	private static ToolContext a2aRun(Person account, boolean allowWrites) {
		return a2aRun(account, READING, allowWrites);
	}

	/**
	 * The tool context of a run that a client starts with a credential granting the given tool
	 * groups.
	 */
	private static ToolContext a2aRun(Person account, Set<String> toolGroups, boolean allowWrites) {
		actAs(account);
		return AgentRunBackend.toolContext(account, toolGroups, allowWrites, null, null, new CancellationToken());
	}

	private static void awaitState(A2ATask task, TaskState expected) throws InterruptedException {
		long deadline = System.currentTimeMillis() + WAIT_MILLIS;
		while (task.state() != expected && System.currentTimeMillis() < deadline) {
			Thread.sleep(10);
		}
		assertEquals("The question of the run must put the task into " + expected + ".", expected,
			task.state());
	}

	private static Person administrator() {
		Person administrator = anyAdministrator();
		assertNotNull("The application must have at least one administrator account.", administrator);
		return administrator;
	}

	private static void assertRefusedByTheCredential(ToolContext run, String toolName) {
		Tool tool = tool(toolName);
		assertFalse("An A2A run must not reach '" + toolName + "', which is outside the credential.",
			run.security().hasToolPermission(tool));
		String reason = run.security().toolDenialReason(tool);
		assertNotNull("A refusal must state a reason.", reason);
		assertTrue("The reason must name the credential: " + reason, reason.contains("credential"));
	}

	/**
	 * Creates the test suite, with the execution store that records the run of the question test.
	 */
	public static Test suite() {
		return suite(SecDemoA2ARunTest.class, AgentExecutionStore.Module.INSTANCE);
	}
}
