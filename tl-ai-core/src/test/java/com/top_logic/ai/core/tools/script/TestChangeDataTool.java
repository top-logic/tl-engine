/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.script;

import java.io.IOException;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.tools.model.ChangeAnswers;
import com.top_logic.ai.tool.api.AnnotatedTools;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.basic.thread.LiveThreads;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.ai.core.agent.ExecutionMode;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.agent.approval.ApprovalCallback;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.model.Agent;
import com.top_logic.ai.core.model.TlAiCoreFactory;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.tools.DiscoverScenario;
import com.top_logic.ai.core.security.ToolChangeSet;
import com.top_logic.ai.core.tools.I18NConstants;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.core.tools.ToolStubs;
import com.top_logic.ai.core.tools.refusal.messages.ApplicationRefusal;
import com.top_logic.ai.core.tools.refusal.messages.Reason;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.json.JsonReader;

/**
 * Tests {@link ChangeDataTool} against real objects in a real knowledge base.
 *
 * <p>
 * Every refusal and every dry run ends on the stored value, not only on the answer: a tool that said
 * "nothing was saved" and saved would pass a test that only read what it said. The runs act as the
 * root account, an administrator, for whom the engine checks no rights, because the engine checks
 * the model access rights inside a script and what is under test here is the tool, not the rights -
 * those are pinned against real accounts in tl-ai-demo. The security checks stay on: the tool refuses
 * to run where they are bypassed.
 * </p>
 */
public class TestChangeDataTool extends BasicTestCase {

	private static final String DESCRIPTION = "`tl.ai.core:Agent#description`";

	private static final String KIND = "`tl.ai.execution:UserMemory#kind`";

	private static final String CAPTION = "`test.objectedit:Cover#caption`";

	/** The name the tool gives the threads of its dry runs. */
	private static final String DRY_RUN_THREAD = "changeData-dry-run";

	private ChangeDataTool _tool;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_tool = new ChangeDataTool();
	}

	@Override
	protected void tearDown() throws Exception {
		_tool.close();
		super.tearDown();
	}

	@Override
	protected void runTest() throws Throwable {
		TLContextManager.<Void, Throwable, RuntimeException> inPersonContext(PersonManager.getManager().getRoot(),
			() -> {
				super.runTest();
				return null;
			});
	}

	/**
	 * A script that changes nothing is refused before anybody is asked to approve it, and pointed to
	 * the tools that read.
	 */
	public void testAScriptThatOnlyReadsIsRefusedAndPointedToQuery() {
		String read = "all(`tl.ai.core:Agent`).size()";

		String early = _tool.refusal(read, null, context());
		ToolResult result = _tool.changeData(read, null, context());

		assertNotNull("A read must be refused before the approval prompt.", early);
		assertContains("query", early);
		assertContains("present", early);
		assertTrue(result.failed());
		assertEquals(early, result.text());
		assertNotNull("A dry run of a read is refused as well.", _tool.refusal(read, true, context()));
	}

	/** A write hidden in a function's argument is still a write, and not refused as a read. */
	public void testAWriteInsideAFunctionIsAWrite() {
		Agent agent = agent("before");

		assertNull(_tool.refusal("toString(" + resolve(agent) + ".set(" + DESCRIPTION + ", 'after'))", true,
			context()));
	}

	/** The dry run answers with the change it would make, and makes none. */
	public void testTheDryRunReportsTheChangeAndSavesNothing() {
		Agent agent = agent("before");

		ToolResult result = _tool.changeData(set(agent, "after"), true, context());

		assertFalse(result.text(), result.failed());
		assertContains("nothing was saved", result.text());
		assertContains("description \"before\" -> \"after\"", result.text());
		assertEquals("before", agent.getDescription());
		assertTrue("A dry run leaves nothing in the caller's transaction context.",
			ToolChangeSet.pending(PersistencyLayer.getKnowledgeBase()).isEmpty());
	}

	/**
	 * The thread a dry run runs on belongs to the tool and ends when the tool is closed, which its
	 * factory does when the tool registry shuts down.
	 */
	public void testCloseEndsTheDryRunThreads() throws Exception {
		Set<Thread> before = LiveThreads.named(DRY_RUN_THREAD).live();
		Agent agent = agent("before");

		ToolResult result = _tool.changeData(set(agent, "after"), true, context());
		assertFalse(result.text(), result.failed());
		LiveThreads.named(DRY_RUN_THREAD).assertSomeStartedSince("The dry run ran on a thread of the tool", before);

		_tool.close();

		LiveThreads.named(DRY_RUN_THREAD).assertNoneStartedSince("The dry run threads end with the tool", before);
	}

	/**
	 * A dry run that is called after the tool was closed is answered with a refusal, starts no
	 * thread and changes nothing.
	 */
	public void testADryRunAfterCloseIsRefused() throws Exception {
		Set<Thread> before = LiveThreads.named(DRY_RUN_THREAD).live();
		Agent agent = agent("before");
		_tool.close();

		ToolResult result = _tool.changeData(set(agent, "after"), true, context());

		assertTrue(result.failed());
		assertEquals(ChangeDataTool.STOPPING, result.text());
		assertEquals("before", agent.getDescription());
		LiveThreads.named(DRY_RUN_THREAD).assertNoneStartedSince("A closed tool starts no dry run", before);
	}

	/**
	 * A dry run in the middle of a turn that already wrote leaves the turn's changes intact: it runs
	 * in a transaction context of its own, so rolling it back cannot fail the turn's.
	 */
	public void testTheDryRunLeavesTheTurnsTransactionIntact() {
		Agent tried = agent("tried");
		Agent written = agent("old");
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();

		try (Transaction turn = kb.beginTransaction()) {
			written.setDescription("written by the turn");
			ToolResult result = _tool.changeData(set(tried, "never"), true, context());
			assertFalse(result.text(), result.failed());
			assertContains("description \"tried\" -> \"never\"", result.text());
			turn.commit();
		}

		assertEquals("written by the turn", written.getDescription());
		assertEquals("tried", tried.getDescription());
	}

	/**
	 * A function with an effect outside the database is not executed in a dry run, and the answer
	 * lists the call with its arguments. The rest of the script runs. Run for real, the answer names
	 * that effect, which the report of the changed data cannot show.
	 */
	public void testTheDryRunListsTheCallsItDidNotExecute() {
		Agent agent = agent("before");
		String script = "{ log('change data'); log('change data'); log('" + "x".repeat(500) + "'); "
			+ set(agent, "after") + " }";

		ToolResult dry = _tool.changeData(script, true, context());

		assertFalse(dry.text(), dry.failed());
		assertContains("description \"before\" -> \"after\"", dry.text());
		assertContains("Not executed, because this is a dry run:", dry.text());
		assertContains("  log(\"info\", \"change data\") - 2 times", dry.text());
		assertContains("  log(\"info\", \"xxx", dry.text());
		assertFalse("A long argument is cut: " + dry.text(), dry.text().contains("x".repeat(100)));
		assertEquals("before", agent.getDescription());

		ToolResult real = inTurn(() -> _tool.changeData(script, false, context()));

		assertContains("description \"before\" -> \"after\"", real.text());
		assertContains("It also called log", real.text());
		assertFalse(real.text(), real.text().contains("Not executed"));
	}

	/** An argument that the run may not see is not in the list of the calls. */
	public void testTheListedCallsHideAnUndiscoverableObject() {
		DiscoverScenario s = new DiscoverScenario();
		Agent agent = agent("before");

		ToolResult result = _tool.changeData("{ log(" + resolve(s._hidden) + "); " + set(agent, "after") + " }", true,
			s.context());

		assertContains("  log(", result.text());
		assertFalse(result.text(), result.text().contains(DiscoverScenario.SECRET));
		assertFalse(result.text(), result.text().contains(ReadFilter.idOf(s._hidden)));
	}

	/** The calls are listed also if the script fails afterwards. */
	public void testAFailedDryRunListsTheCallsItDidNotExecute() {
		ToolResult result = _tool.changeData("{ log('change data'); all(`tl.ai.core:Agent`).filter(a -> false)"
			+ ".singleElement().set(" + DESCRIPTION + ", 'x') }", true, context());

		assertContains("the script failed", result.text());
		assertContains("Not executed, because this is a dry run:", result.text());
		assertContains("  log(\"info\", \"change data\")", result.text());
	}

	/** A function of the application that creates an object is run by a dry run like by the change. */
	public void testTheDryRunExecutesAConfiguredFunction() {
		TLClass area = (TLClass) TLModelUtil.findType("test.reactions:Area");
		int before = MetaElementUtil.getAllInstancesOf(area, TLObject.class).size();

		ToolResult dry = _tool.changeData("myCreate('A')", true, context());

		assertFalse(dry.text(), dry.failed());
		assertContains("nothing was saved", dry.text());
		assertContains("created 1 object", dry.text());
		assertContains("test.reactions:Area", dry.text());
		assertEquals(before, MetaElementUtil.getAllInstancesOf(area, TLObject.class).size());

		ToolResult real = inTurn(() -> _tool.changeData("myCreate('A')", false, context()));

		assertContains("created 1 object", real.text());
		assertEquals(before + 1, MetaElementUtil.getAllInstancesOf(area, TLObject.class).size());
	}

	/** A reference stored as a link is reported on the object that holds it, with both values. */
	public void testAChangedReferenceIsReportedWithItsValues() {
		TLObject memory = memory("FACT");

		ToolResult result = _tool.changeData(resolve(memory) + ".set(" + KIND
			+ ", `tl.ai.execution:MemoryKind#PREFERENCE`)", true, context());

		assertContains("kind " + ReadFilter.identityJson(classifier("FACT")) + " -> "
			+ ReadFilter.identityJson(classifier("PREFERENCE")), result.text());
		assertEquals("FACT", kindOf(memory));
	}

	/**
	 * A translated attribute, whose translations the engine keeps in rows of a table of their own, is
	 * reported on the object holding it, with both values: the report reads the engine's bookkeeping
	 * of the transaction (Gitea #638).
	 */
	public void testAChangedTranslationIsReportedWithItsValues() {
		TLObject cover = cover("one");

		ToolResult result = _tool.changeData(resolve(cover) + ".set(" + CAPTION + ", #(\"two\"@en))", true,
			context());

		assertContains("changed 1 object", result.text());
		assertContains("caption \"one\" -> \"two\"", result.text());
	}

	/**
	 * Deleting an object another one refers to changes that other one too, and the report shows the
	 * reference as it was - naming an object that no longer exists - without failing the change.
	 */
	public void testDeletingAReferencedObjectIsMadeAndReported() {
		TLObject session = session();
		TLObject memory = memory("FACT");
		inTurn(() -> {
			memory.tUpdate(memory.tType().getPart("session"), session);
			return null;
		});

		ToolResult dry = _tool.changeData(resolve(session) + ".delete()", true, context());
		ToolResult made = inTurn(() -> _tool.changeData(resolve(session) + ".delete()", false, context()));

		assertContains("deleted", dry.text());
		assertFalse(made.text(), made.failed());
		assertContains("deleted", made.text());
		assertContains("session", made.text());
		assertFalse("The session is gone.", session.tValid());
		assertNull(memory.tValue(memory.tType().getPart("session")));
	}

	/**
	 * (k) The report names a changed object the run may discover but not read by its identity, with
	 * the attribute it may read, and a changed object it may not discover without any sign of it.
	 */
	public void testTheReportNamesADiscoverableObjectAndHidesAnUndiscoverableOne() {
		DiscoverScenario s = new DiscoverScenario();
		String note = DiscoverScenario.attribute(DiscoverScenario.PART, DiscoverScenario.NOTE);

		ToolResult result = _tool.changeData("{ d = " + resolve(s._discovered) + ".set(" + note
			+ ", 'changed'); h = " + resolve(s._hidden) + ".set(" + note + ", 'changed') }", true, s.context());

		assertContains("changed 2 objects", result.text());
		assertContains(ReadFilter.identityJson(s._discovered) + ": " + DiscoverScenario.NOTE + " \""
			+ DiscoverScenario.VISIBLE_NOTE + "\" -> \"changed\"", result.text());
		assertContains("changed an object your account may not see", result.text());
		assertFalse(result.text(), result.text().contains(ReadFilter.idOf(s._hidden)));
		assertFalse(result.text(), result.text().contains(DiscoverScenario.SECRET));
	}

	/** A violated constraint is named by the dry run, before anybody is asked to approve the change. */
	public void testTheDryRunNamesABrokenRule() {
		Agent agent = agent("before");

		ToolResult result =
			_tool.changeData(resolve(agent) + ".set(`tl.ai.core:Agent#name`, null)", true, context());

		assertContains("rules would refuse the change", result.text());
		assertEquals(List.of("name"), refusedAttributes(result.text()));
	}

	/** The change is made in the turn's transaction, and the answer says what it changed. */
	public void testTheChangeIsMadeAndReported() {
		Agent agent = agent("before");

		ToolResult result = inTurn(() -> _tool.changeData(set(agent, "after"), false, context()));

		assertFalse(result.text(), result.failed());
		assertContains("changed 1 object", result.text());
		assertContains("description \"before\" -> \"after\"", result.text());
		assertEquals("after", agent.getDescription());
	}

	/**
	 * A change the model's rules refuse fails the call, so that the agent loop rolls the turn back -
	 * what a script wrote cannot be taken back on its own.
	 */
	public void testAChangeThatBreaksARuleFailsTheTurn() {
		Agent agent = agent("before");
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();

		try (Transaction turn = kb.beginTransaction()) {
			try {
				_tool.changeData(resolve(agent) + ".set(`tl.ai.core:Agent#name`, null)", false, context());
				fail("A change that breaks a rule must fail the call.");
			} catch (IllegalStateException ex) {
				assertEquals(List.of("name"), refusedAttributes(ex.getMessage()));
				assertContains(ChangeAnswers.ROLLED_BACK, ex.getMessage());
			}
		}
		assertNotNull(agent.getName());
	}

	/** A script that fails while it runs fails the call, and is a dry run's answer instead. */
	public void testAFailingScriptFailsTheChangeAndIsTheDryRunsAnswer() {
		String failing = "all(`tl.ai.core:Agent`).filter(a -> false).singleElement().set(" + DESCRIPTION + ", 'x')";

		ToolResult dry = _tool.changeData(failing, true, context());
		assertContains("the script failed", dry.text());

		try (Transaction turn = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			_tool.changeData(failing, false, context());
			fail("A script that fails must fail the call.");
		} catch (IllegalStateException ex) {
			assertContains(ChangeAnswers.ROLLED_BACK, ex.getMessage());
		}
	}

	/**
	 * The model reads why the change failed, in English, and that it was rolled back - for a script
	 * that fails with a translated message or an untranslated one, and for a rule of the
	 * application.
	 */
	public void testTheModelReadsThatAFailedChangeIsRolledBack() {
		ToolCatalog catalog = new ToolCatalog();
		catalog.register(_tool);
		Agent agent = agent("before");
		String change = resolve(agent) + ".set(" + DESCRIPTION + ", ";

		String translated = failure(catalog, change + "today().withDayAdded(30))");
		assertContains("The script failed: ", translated);
		assertContains(ChangeAnswers.ROLLED_BACK, translated);

		String untranslated = failure(catalog, change + "throw('broken'))");
		assertContains("The script failed: broken", untranslated);
		assertContains(ChangeAnswers.ROLLED_BACK, untranslated);

		String refused = failure(catalog, resolve(agent) + ".set(`tl.ai.core:Agent#name`, null)");
		assertEquals(List.of("name"), refusedAttributes(refused));
		assertContains(ChangeAnswers.ROLLED_BACK, refused);
	}

	/** What the model reads about a call of the tool that fails, for a German user. */
	private static String failure(ToolCatalog catalog, String script) {
		ThreadContext thread = ThreadContext.getThreadContext();
		Locale before = thread.getCurrentLocale();
		thread.setCurrentLocale(Locale.GERMAN);
		try (Transaction turn = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			String arguments = ReadFilter.json(Map.of("script", script));
			ToolResultMessage result = catalog.execute(new ToolCall("1", "changeData", arguments), context());
			return ((ToolState.Failed) result.state()).error();
		} finally {
			thread.setCurrentLocale(before);
		}
	}

	/** Making a change costs the right to change data; its dry run does not. */
	public void testAChangeNeedsTheRightToChangeData() {
		Agent agent = agent("before");
		ToolContext withoutDataWrite = context("Permission denied: no data.write.");

		assertEquals("Permission denied: no data.write.", _tool.refusal(set(agent, "after"), null, withoutDataWrite));
		assertNull(_tool.refusal(set(agent, "after"), true, withoutDataWrite));
		assertFalse(_tool.changeData(set(agent, "after"), true, withoutDataWrite).failed());
		assertEquals("before", agent.getDescription());
	}

	/** A system context checks no rights and records no author: no change is made there. */
	public void testASystemContextIsRefused() {
		Agent agent = agent("kept");
		ThreadContext.inSystemContext(TestChangeDataTool.class, () -> {
			assertContains("system context", _tool.refusal(set(agent, "x"), null, context()));
			assertContains("system context", _tool.refusal(set(agent, "x"), true, context()));
		});
		assertEquals("kept", agent.getDescription());
	}

	/** A script that does not compile is refused before it runs, with the engine's reason. */
	public void testAScriptThatDoesNotCompileIsRefused() {
		String refusal = _tool.refusal("all(`tl.ai.core:NoSuchType`).foreach(x -> $x.delete())", null, context());

		assertContains("does not compile", refusal);
	}

	/** The answer to a script that cannot be read names the line and the column of the error. */
	public void testAnUnreadableScriptIsRefusedWithThePlaceOfTheError() {
		Agent agent = agent("kept");

		String script = set(agent, "x");
		ToolResult trailing = _tool.changeData("\n" + script + ")", null, context());
		ToolResult unknown = _tool.changeData("1 +\n  ~2", null, context());
		ToolResult syntax = _tool.changeData("n -> n.toLowerCase()", null, context());

		assertTrue(trailing.failed());
		assertContains("line 2 column " + (script.length() + 1) + ": The closing bracket \")\"", trailing.text());
		assertTrue(unknown.failed());
		assertContains("line 2 column 3: ", unknown.text());
		assertTrue(syntax.failed());
		assertContains("line 1 column 7: ", syntax.text());
		assertEquals("kept", agent.getDescription());
	}

	/** The tool writes, needs the script capability, and its dry run is a read. */
	public void testTheDryRunOfTheWriteToolIsARead() {
		Tool tool = AnnotatedTools.from(_tool).get(0);

		assertEquals("changeData", tool.name());
		assertEquals(ToolMode.DATA_WRITE, tool.mode());
		assertEquals(ToolGroups.SCRIPT, tool.group());
		assertEquals(ToolMode.READ, tool.mode(Map.of("script", "x", "dryRun", true)));
		assertEquals(ToolMode.DATA_WRITE, tool.mode(Map.of("script", "x")));
		assertNotNull(tool.refusal(Map.of("script", "all(`tl.ai.core:Agent`)"), context()));
	}

	/**
	 * The approval card of a script shows the script: the tool's commit message is the same for
	 * every script and would hide what runs behind a closed details section.
	 */
	public void testTheApprovalCardShowsTheScriptNotTheFixedMessage() {
		Tool tool = AnnotatedTools.from(_tool).get(0);
		ToolCall call = new ToolCall("call-1", "changeData",
			"{\"script\":\"all(`tl.ai.core:Agent`).foreach(a -> $a.delete())\"}");

		assertEquals(I18NConstants.DATA_CHANGED_BY_SCRIPT, ToolCatalog.commitMessage(tool, call, context()));
		assertNull(ToolCatalog.approvalSummary(tool, call, context()));
	}

	/**
	 * Only a message that carries values of the call stands in for its arguments: the text a
	 * commit-message script computed does, the configured label of a script tool does not.
	 */
	public void testOnlyAMessageWithValuesOfTheCallIsASummary() {
		ToolCall call = new ToolCall("call-1", "setPrice", "{\"price\":450}");
		Tool computed = ToolStubs.builder("setPrice").mode(ToolMode.DATA_WRITE)
			.commitMessage(ResKey.text("Price set to 450")).build();
		Tool labelled = ToolStubs.builder("setPrice").mode(ToolMode.DATA_WRITE)
			.commitMessage(ResKey.builder().add(Locale.ENGLISH, "Set price").build()).build();

		assertEquals("Price set to 450", ToolCatalog.approvalSummary(computed, call, context()));
		assertNull(ToolCatalog.approvalSummary(labelled, call, context()));
	}

	private static <T> T inTurn(Supplier<T> call) {
		try (Transaction turn = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			T result = call.get();
			turn.commit();
			return result;
		}
	}

	private static String set(Agent agent, String description) {
		return resolve(agent) + ".set(" + DESCRIPTION + ", '" + description + "')";
	}

	private static TLObject classifier(String name) {
		return (TLObject) TLModelUtil.findPart("tl.ai.execution:MemoryKind#" + name);
	}

	private static String resolve(TLObject object) {
		return "\"" + ReadFilter.idOf(object) + "\".objectResolveKey()";
	}

	private static Agent agent(String description) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			Agent agent = TlAiCoreFactory.getInstance().createAgent();
			agent.tUpdate(TlAiCoreFactory.getNameAgentAttr(), "change-data-" + System.nanoTime());
			agent.setDescription(description);
			tx.commit();
			return agent;
		}
	}

	private static TLObject memory(String kind) {
		TLClass type = (TLClass) TLModelUtil.findType("tl.ai.execution:UserMemory");
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			TLObject memory = ModelService.getInstance().getFactory().createObject(type, null);
			memory.tUpdate(type.getPart("owner"), PersonManager.getManager().getRoot());
			memory.tUpdate(type.getPart("kind"), TLModelUtil.findPart("tl.ai.execution:MemoryKind#" + kind));
			memory.tUpdate(type.getPart("text"), "Prefers short answers.");
			memory.tUpdate(type.getPart("createdAt"), new Date());
			tx.commit();
			return memory;
		}
	}

	private static TLObject cover(String caption) {
		TLClass type = (TLClass) TLModelUtil.findType("test.objectedit:Cover");
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			TLObject cover = ModelService.getInstance().getFactory().createObject(type, null);
			cover.tUpdate(type.getPart("caption"), ResKey.builder().add(Locale.ENGLISH, caption).build());
			tx.commit();
			return cover;
		}
	}

	private static TLObject session() {
		TLClass type = (TLClass) TLModelUtil.findType("tl.ai.execution:AgentSession");
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			TLObject session = ModelService.getInstance().getFactory().createObject(type, null);
			session.tUpdate(type.getPart("kind"), TLModelUtil.findPart("tl.ai.execution:SessionKind#CHAT"));
			session.tUpdate(type.getPart("createdAt"), new Date());
			tx.commit();
			return session;
		}
	}

	private static String kindOf(TLObject memory) {
		Object kind = memory.tValue(memory.tType().getPart("kind"));
		return kind == null ? null : ((com.top_logic.model.TLClassifier) kind).getName();
	}

	private static ToolContext context() {
		return context(null);
	}

	private static ToolContext context(String dataWriteDenial) {
		return new ToolContext(new SecurityContext() {

			@Override
			public boolean hasToolPermission(Tool tool) {
				return true;
			}

			@Override
			public String capabilityDenialReason(String capability, String operation) {
				return ToolGroups.DATA_WRITE.equals(capability) ? dataWriteDenial : null;
			}

			@Override
			public ModelSecurity modelSecurity() {
				return ModelSecurity.UNCHECKED;
			}

			@Override
			public ExecutionMode executionMode() {
				return ExecutionMode.DEVELOPMENT;
			}
		}, ApprovalCallback.AUTO_APPROVE, TransactionScope.NOOP);
	}

	/**
	 * The attributes the structured refusal of the application in the given answer names - the
	 * refusal is the line of the answer that is a JSON object.
	 */
	private static List<String> refusedAttributes(String answer) {
		String json = answer.lines().filter(line -> line.startsWith("{")).findFirst()
			.orElseThrow(() -> new AssertionError("No structured refusal in: " + answer));
		try {
			ApplicationRefusal refusal = ApplicationRefusal.readApplicationRefusal(new JsonReader(new StringR(json)));
			assertTrue("A refusal of the application: " + json, refusal.isRefused());
			return refusal.getReasons().stream().map(Reason::getAttribute).toList();
		} catch (IOException ex) {
			throw new AssertionError("Not a structured refusal: " + json, ex);
		}
	}

	/** The knowledge base, the model and real accounts: these tests work on real model objects. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestChangeDataTool.class), ModelService.Module.INSTANCE));
	}
}
