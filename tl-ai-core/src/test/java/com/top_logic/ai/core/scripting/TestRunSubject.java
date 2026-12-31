/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.scripting;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.RunSecurityBinding;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.AgentExecutionStore.SessionKind;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.message.Message;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.ScriptedModel;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedModel.Script;
import com.top_logic.ai.core.provider.ScriptedProvider;
import com.top_logic.ai.core.provider.ScriptedProviderOverride;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.RunEntryPoint;
import com.top_logic.ai.core.security.RunPrincipal;
import com.top_logic.ai.core.security.RunSecurity;
import com.top_logic.ai.core.security.SecurityContextProxy;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.HistoryManager;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * The TL-Script function {@code aiRunSubject} tells the script of a tool the object that the run is
 * about, which {@code aiChat}, {@code aiAgentChat} and {@code aiCallTool} take as argument
 * {@code subject}.
 *
 * <p>
 * The subjects are conversations of one account. Under the access policy that this module ships for
 * conversations, only their owner and an administrator may read them. The tools stand in the test
 * configuration of this module, and the model is a scripted one.
 * </p>
 */
public class TestRunSubject extends BasicTestCase {

	private static final String MODEL = "test-subject-model";

	private static final String READ_SUBJECT = "readSubject";

	private static final String READ_SUBJECT_NAME = "test-run-subject." + READ_SUBJECT;

	private static final String RENAME_SUBJECT = "renameSubject";

	private static final String RENAME_SUBJECT_NAME = "test-run-subject." + RENAME_SUBJECT;

	private static final String NO_SUBJECT = "no subject";

	private static final String AGENT = "Test_RunSubject";

	/** What a run that a test starts inside another one is asked. */
	private static final String INNER = "INNER";

	private static final String FIRST_TITLE = "First run subject";

	private static final String SECOND_TITLE = "Second run subject";

	private static final String CALL_READ_SUBJECT = "aiCallTool('" + READ_SUBJECT_NAME + "', null)";

	/** May read {@link #_first} and {@link #_second}. */
	private static Person owner;

	/** May read neither of them. */
	private static Person stranger;

	private AgentSession _first;

	private AgentSession _second;

	private ScriptedProviderOverride _providers;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (owner == null) {
			owner = TestPerson.createPerson("run-subject-reader");
			stranger = TestPerson.createPerson("run-subject-outsider");
		}
		_first = conversation(FIRST_TITLE);
		_second = conversation(SECOND_TITLE);
		_providers = ScriptedProviderOverride.install(MODEL, List.of(MODEL));
		ScriptedProvider.install(calling(READ_SUBJECT));
	}

	@Override
	protected void tearDown() throws Exception {
		_providers.restore();
		for (AgentSession session : List.of(_first, _second)) {
			delete(session);
		}
		super.tearDown();
	}

	/** A tool of {@code aiChat} reads the object the call names, and the model is not told it. */
	public void testToolOfAiChat() {
		eval(owner, "s -> aiChat(['Hello'], tools: ['" + READ_SUBJECT_NAME + "'], subject: $s)", _first);

		assertResults(FIRST_TITLE);
		String asked = String.valueOf(ScriptedProvider.requests().get(0));
		assertFalse("The model must not be told the subject: " + asked, asked.contains(FIRST_TITLE));
	}

	/** Without the argument, a call of {@code aiChat} outside a run has no subject. */
	public void testAiChatWithoutSubject() {
		eval(owner, "aiChat(['Hello'], tools: ['" + READ_SUBJECT_NAME + "'])");

		assertResults(NO_SUBJECT);
	}

	/** An account that may not read the object it names gets a call without a subject. */
	public void testUnreadableSubjectOfAiChat() {
		eval(stranger, "s -> aiChat(['Hello'], tools: ['" + READ_SUBJECT_NAME + "'], subject: $s)", _first);

		assertResults(NO_SUBJECT);
	}

	/** A tool of an agent that {@code aiAgentChat} runs reads the object the call names. */
	public void testToolOfAiAgentChat() {
		eval(owner, "s -> aiAgentChat('" + AGENT + "', 'Hello', $s)", _first);
		assertResults(FIRST_TITLE);

		ScriptedProvider.install(calling(READ_SUBJECT));
		eval(owner, "aiAgentChat('" + AGENT + "', 'Hello')");
		assertResults(NO_SUBJECT);
	}

	/** A tool that {@code aiCallTool} calls reads the object the call names, if the account may. */
	public void testToolOfAiCallTool() {
		String callAbout = "s -> aiCallTool('" + READ_SUBJECT_NAME + "', null, subject: $s)";

		assertContains(FIRST_TITLE, eval(owner, callAbout, _first));
		assertContains(NO_SUBJECT, eval(stranger, callAbout, _first));
		assertContains(NO_SUBJECT, eval(owner, CALL_READ_SUBJECT));
	}

	/** Tools that run at the same time on threads of their own read the subject of their run. */
	public void testParallelTools() {
		CyclicBarrier bothRunning = new CyclicBarrier(2);
		Set<Thread> threads = Collections.synchronizedSet(new HashSet<>());
		QueryExecutor subject = compile("aiRunSubject()");
		ScriptWorkTool.install(() -> {
			threads.add(Thread.currentThread());
			try {
				bothRunning.await(30, TimeUnit.SECONDS);
			} catch (Exception ex) {
				throw new IllegalStateException("The tools must run at the same time.", ex);
			}
			return title(subject.execute());
		});
		ScriptedProvider.install(calling(ScriptWorkTool.TOOL, ScriptWorkTool.TOOL));

		eval(owner, "s -> aiChat(['Hello'], tools: ['" + ScriptWorkTool.NAME + "'], subject: $s)", _first);

		assertResults(FIRST_TITLE, FIRST_TITLE);
		assertEquals(2, threads.size());
	}

	/**
	 * A run that the script of a tool starts has the subject the script names, or else the one of the
	 * outer run. After it, the script is about the subject of the outer run again.
	 */
	public void testNestedRuns() {
		List<String> seen = new ArrayList<>();
		ScriptWorkTool.install(() -> {
			seen.add(title(evalHere("aiRunSubject()")));
			evalHere("s -> aiChat(['" + INNER + "'], tools: ['" + READ_SUBJECT_NAME + "'], subject: $s)", _second);
			seen.add(title(evalHere("aiRunSubject()")));
			evalHere("aiChat(['" + INNER + "'], tools: ['" + READ_SUBJECT_NAME + "'])");
			seen.add(String.valueOf(
				evalHere("s -> aiCallTool('" + READ_SUBJECT_NAME + "', null, subject: $s)", _second)));
			seen.add(String.valueOf(evalHere(CALL_READ_SUBJECT)));
			seen.add(title(evalHere("aiRunSubject()")));
			return "done";
		});
		Script inner = calling(READ_SUBJECT);
		Script outer = calling(ScriptWorkTool.TOOL);
		ScriptedProvider.install((request, turn) -> (isInner(request) ? inner : outer).reply(request, turn));

		eval(owner, "s -> aiChat(['Hello'], tools: ['" + ScriptWorkTool.NAME + "'], subject: $s)", _first);

		assertEquals(String.valueOf(seen), 5, seen.size());
		assertEquals(FIRST_TITLE, seen.get(0));
		assertEquals("After a nested run about another object.", FIRST_TITLE, seen.get(1));
		assertContains(SECOND_TITLE, seen.get(2));
		assertContains(FIRST_TITLE, seen.get(3));
		assertEquals(FIRST_TITLE, seen.get(4));
		List<String> innerResults = ScriptedProvider.requests().stream()
			.filter(TestRunSubject::isInner)
			.flatMap(request -> results(request).stream())
			.toList();
		assertEquals(String.valueOf(innerResults), 2, innerResults.size());
		assertContains(SECOND_TITLE, innerResults.get(0));
		assertContains(FIRST_TITLE, innerResults.get(1));
	}

	/** The commit message of a tool of {@code aiChat} is computed in the run, too. */
	public void testCommitMessageOfAToolOfAiChat() {
		Person root = PersonManager.getManager().getRoot();
		HistoryManager history = PersistencyLayer.getKnowledgeBase().getHistoryManager();
		long before = history.getLastRevision();
		ScriptedProvider.install(calling(RENAME_SUBJECT));

		eval(root, "s -> aiChat(['Hello'], tools: ['" + RENAME_SUBJECT_NAME + "'], subject: $s)", _first);

		HistoryUtils.updateSessionRevision();
		assertEquals("Renamed", _first.getTitle());
		List<String> messages = new ArrayList<>();
		for (long commit = before + 1; commit <= history.getLastRevision(); commit++) {
			Revision revision = history.getRevision(commit);
			messages.add(String.valueOf(revision.getLog()));
		}
		assertTrue("A commit must name the subject: " + messages,
			messages.stream().anyMatch(message -> message.contains("Renamed " + FIRST_TITLE)));
	}

	/** The dry run of a change executes the script on a thread of its own, about the same subject. */
	public void testDryRunOfAChange() {
		Person root = PersonManager.getManager().getRoot();
		ScriptedProvider.install((request, turn) -> turn == 0
			? Reply.of(new ToolCall("call-" + newId(), "changeData",
				"{\"script\": \"aiRunSubject().set(`tl.ai.execution:AgentSession#title`, 'Tried')\", \"dryRun\": true}"))
			: Reply.text("Done."));

		eval(root, "s -> aiChat(['Hello'], tools: ['script-exec.changeData'], subject: $s)", _first);

		assertResults(FIRST_TITLE);
		HistoryUtils.updateSessionRevision();
		assertEquals(FIRST_TITLE, _first.getTitle());
	}

	/** A subject that is deleted while the run goes on is no longer handed out. */
	public void testSubjectDeletedDuringTheRun() {
		Script calling = calling(READ_SUBJECT);
		ScriptedProvider.install((request, turn) -> {
			if (turn == 1) {
				delete(_first);
			}
			return turn < 2 ? toolCalls(READ_SUBJECT) : calling.reply(request, turn);
		});

		eval(PersonManager.getManager().getRoot(),
			"s -> aiChat(['Hello'], tools: ['" + READ_SUBJECT_NAME + "'], subject: $s)", _first);

		List<ProviderRequest> requests = ScriptedProvider.requests();
		List<String> results = results(requests.get(requests.size() - 1));
		assertEquals(String.valueOf(results), 2, results.size());
		assertContains(FIRST_TITLE, results.get(0));
		assertContains(NO_SUBJECT, results.get(1));
	}

	/** A deleted object is handed to nobody, also not to an administrator, who may read everything. */
	public void testDeletedSubjectIsNotHandedOut() {
		Person root = PersonManager.getManager().getRoot();
		TLContextManager.inPersonContext(root, () -> {
			try (RunSecurityBinding.Binding run = RunSecurityBinding.bind(
				RunSecurity.contextFor(new RunPrincipal(root, RunEntryPoint.SCRIPT, false, null, _first)))) {
				assertEquals(_first, AIScriptFunctions.runSubject());
				delete(_first);
				assertNull(AIScriptFunctions.runSubject());
			}
		});
	}

	/**
	 * The function itself asks whether the run may read the object: an account that lost Read during
	 * the run gets nothing, also in a script that is executed without access checks.
	 */
	public void testTheAccountOfTheRunMustStillReadTheSubject() {
		RunPrincipal unchecked = new RunPrincipal(stranger, RunEntryPoint.SCRIPT, false, null, _first);
		SecurityContext security = new SecurityContextProxy(
			RunSecurity.contextFor(new RunPrincipal(stranger, RunEntryPoint.SCRIPT, false))) {
			@Override
			public RunPrincipal principal() {
				return unchecked;
			}
		};
		QueryExecutor subject = compile("aiRunSubject()");
		try (RunSecurityBinding.Binding run = RunSecurityBinding.bind(security)) {
			assertNull(TLContextManager.inPersonContext(stranger, () -> subject.execute()));
			assertNull(TLContextManager.inPersonContext(stranger,
				() -> ThreadContext.withoutSecurityChecks(() -> subject.execute())));
			assertNull(TLContextManager.inPersonContext(owner, () -> subject.execute()));
			assertNull(ThreadContext.inSystemContext(TestRunSubject.class, () -> subject.execute()));
		}
	}

	/**
	 * A script without access checks that names an object its account may not read starts a run without
	 * a subject.
	 */
	public void testUnreadableSubjectNamedWithoutAccessChecks() {
		Object answer = TLContextManager.inPersonContext(stranger, () -> ThreadContext.withoutSecurityChecks(
			() -> evalHere("s -> aiCallTool('" + READ_SUBJECT_NAME + "', null, subject: $s)", _first)));

		assertContains(NO_SUBJECT, answer);
	}

	/**
	 * A compiled script asks for the subject in each evaluation: the compiler neither folds the call
	 * nor keeps its result, also where a search can go to the database.
	 */
	public void testEachEvaluationAsksAgain() {
		QueryExecutor subject = compile("aiRunSubject()");
		QueryExecutor search = compile("all(`tl.ai.execution:AgentSession`).filter(s -> $s == aiRunSubject())");
		TLContextManager.inPersonContext(owner, () -> {
			assertNull(subject.execute());
			assertEquals(0, ((Collection<?>) search.execute()).size());
			for (AgentSession session : List.of(_first, _second, _first)) {
				try (RunSecurityBinding.Binding run = RunSecurityBinding.bind(
					RunSecurity.contextFor(new RunPrincipal(owner, RunEntryPoint.SCRIPT, false, null, session)))) {
					assertEquals(session, subject.execute());
					assertEquals(List.of(session), new ArrayList<>((Collection<?>) search.execute()));
				}
			}
			assertNull(subject.execute());
		});
	}

	/** The name of the argument is the one TL-Script takes from the Java parameters. */
	public void testArgumentName() {
		String argument = AIScriptFunctions.SUBJECT_ARGUMENT;

		assertContains(FIRST_TITLE,
			eval(owner, "s -> aiCallTool('" + READ_SUBJECT_NAME + "', null, " + argument + ": $s)", _first));
		eval(owner, "s -> aiAgentChat('" + AGENT + "', 'Hello', " + argument + ": $s)", _first);
		assertResults(FIRST_TITLE);
	}

	/** Whether the request is one of a run that a tool started with {@link #INNER}. */
	private static boolean isInner(ProviderRequest request) {
		return String.valueOf(request.messages().get(0)).contains(INNER);
	}

	/** A model that calls the given tools in one turn, and answers in the next. */
	private static Script calling(String... tools) {
		return (request, turn) -> turn == 0 ? toolCalls(tools) : Reply.text("Done.");
	}

	private static Reply toolCalls(String... tools) {
		List<ToolCall> calls = new ArrayList<>();
		for (String tool : tools) {
			calls.add(new ToolCall("call-" + newId(), tool, "{}"));
		}
		return Reply.of(calls).withFinishReason(ScriptedModel.TOOL_USE);
	}

	private static String newId() {
		return UUID.randomUUID().toString();
	}

	/** Asserts what the tools of the only run answered, as the last request to the model has it. */
	private static void assertResults(String... expected) {
		List<ProviderRequest> requests = ScriptedProvider.requests();
		List<String> results = results(requests.get(requests.size() - 1));
		assertEquals(String.valueOf(results), expected.length, results.size());
		for (int n = 0; n < expected.length; n++) {
			assertContains(expected[n], results.get(n));
		}
	}

	private static List<String> results(ProviderRequest request) {
		List<String> results = new ArrayList<>();
		for (Message message : request.messages()) {
			if (message instanceof ToolResultMessage result) {
				assertTrue("The tool must not fail: " + result.state(),
					result.state() instanceof ToolState.Completed);
				results.add(((ToolState.Completed) result.state()).result());
			}
		}
		return results;
	}

	private static void assertContains(String expected, Object actual) {
		assertTrue("Expected '" + expected + "' in: " + actual, String.valueOf(actual).contains(expected));
	}

	private static String title(Object subject) {
		return subject == null ? NO_SUBJECT : ((AgentSession) subject).getTitle();
	}

	/** A conversation of {@link #owner} with the given title. */
	private static AgentSession conversation(String title) {
		AgentSession session = AgentExecutionStore.getInstance().createSession(SessionKind.CHAT, owner, title);
		HistoryUtils.updateSessionRevision();
		return session;
	}

	/** Deletes the given object, if it still exists. */
	private static void delete(TLObject object) {
		ThreadContext.inSystemContext(TestRunSubject.class, () -> {
			HistoryUtils.updateSessionRevision();
			if (object.tValid()) {
				try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
					object.tDelete();
					tx.commit();
				}
			}
		});
		HistoryUtils.updateSessionRevision();
	}

	/** Evaluates the script as the given account. */
	private static Object eval(Person account, String script, Object... arguments) {
		return TLContextManager.inPersonContext(account, () -> evalHere(script, arguments));
	}

	/** Evaluates the script in the context of the current thread, as the script of a tool. */
	private static Object evalHere(String script, Object... arguments) {
		return compile(script).executeWith(Args.some(arguments));
	}

	private static QueryExecutor compile(String script) {
		try {
			return QueryExecutor.compile(ExprFormat.INSTANCE.getValue("script", script));
		} catch (ConfigurationException ex) {
			throw new AssertionError("The test script does not parse: " + script, ex);
		}
	}

	/** The services of an agent run, and those of the conversations and of their access policy. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestRunSubject.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ToolRegistryService.Module.INSTANCE,
				TopLogicAgentDefinitions.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				AgentRuntimeService.Module.INSTANCE,
				AgentApplicationService.Module.INSTANCE,
				AgentPolicyService.Module.INSTANCE));
	}
}
