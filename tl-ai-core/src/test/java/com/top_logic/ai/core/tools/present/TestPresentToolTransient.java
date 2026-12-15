/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.present;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Assert;
import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.security.ModelAccessRightsSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.tools.DiscoverScenario;
import com.top_logic.ai.core.tools.script.TLScriptExecutor;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.model.ModelService;

/**
 * Tests that {@link PresentTool} shows transient objects its query creates, and still changes no
 * stored data.
 *
 * <p>
 * The rights are the engine's own ({@link ModelAccessRightsSecurity}), of an account without any
 * role: a transient object is not access controlled, so it is shown to anybody.
 * </p>
 */
public class TestPresentToolTransient extends BasicTestCase {

	private static final String ITEM = "`" + DiscoverScenario.MODULE + ":Item`";

	private static final String ITEM_NAME = "`" + DiscoverScenario.MODULE + ":Item#name`";

	private static final String TRANSIENT_ITEMS = "list(\"a\", \"b\").map(n -> {o = new(" + ITEM
		+ ", transient: true); $o.set(" + ITEM_NAME + ", $n); $o;})";

	private static Person _nobody;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		if (_nobody == null) {
			_nobody = TestPerson.createPerson("present-transient-nobody");
		}
	}

	/** A query creating transient objects and setting their attributes is shown as a table. */
	public void testTableOfTransientObjects() {
		Recorder tool = new Recorder();

		String answer = presentAs(_nobody, tool, TRANSIENT_ITEMS);

		List<TLObject> shown = tool.shown().objects();
		assertEquals(answer, PresentAs.TABLE, tool.shown().as());
		assertEquals(answer, 2, shown.size());
		for (TLObject obj : shown) {
			assertTrue(answer, obj.tTransient());
		}
		assertEquals("a", shown.get(0).tValueByName("name"));
		assertEquals("b", shown.get(1).tValueByName("name"));
	}

	/** Rows of a class of a module the query defines with modelInstantiateModule(...) are shown as a table. */
	public void testTableOfTransientModule() {
		Recorder tool = new Recorder();

		String answer = presentAs(_nobody, tool, "{m = modelInstantiateModule('<module name=\"tmp.figures\">"
			+ "<class name=\"Figure\"><attributes><property name=\"name\" type=\"tl.core:String\"/>"
			+ "<property name=\"amount\" type=\"tl.core:Double\"/></attributes></class></module>'); "
			+ "t = $m.get(`tl.model:TLModule#types`).indexBy(x -> $x.get(`tl.model:TLType#name`))['Figure']; "
			+ "list(1, 2, 3).map(n -> {o = new($t, transient: true); "
			+ "$o.set($t.attribute('name'), 'Entry ' + toString($n)); "
			+ "$o.set($t.attribute('amount'), $n * 1.5); $o;})}");

		List<TLObject> shown = tool.shown().objects();
		assertEquals(answer, PresentAs.TABLE, tool.shown().as());
		assertEquals(answer, 3, shown.size());
		assertEquals("Figure", shown.get(0).tType().getName());
		assertEquals("Entry 2", shown.get(1).tValueByName("name"));
		assertEquals(4.5, ((Number) shown.get(2).tValueByName("amount")).doubleValue(), 0.0);
	}

	/**
	 * A tree of classes of a module the query defines with modelInstantiateModule(...) is shown as a tree
	 * table, and 'types' names the classes of that module.
	 */
	public void testTreeOfTransientModule() {
		Recorder tool = new Recorder();
		String query = "{m = modelInstantiateModule('<module name=\"tmp.report\">"
			+ "<class name=\"Month\"><attributes><property name=\"name\" type=\"tl.core:String\"/>"
			+ "<reference name=\"entries\" type=\"Entry\" multiple=\"true\" ordered=\"true\"/>"
			+ "</attributes></class>"
			+ "<class name=\"Entry\"><attributes><property name=\"amount\" type=\"tl.core:Double\"/>"
			+ "</attributes></class></module>'); "
			+ "t = $m.get(`tl.model:TLModule#types`).indexBy(x -> $x.get(`tl.model:TLType#name`)); "
			+ "list('2026-06', '2026-07').map(n -> {o = new($t['Month'], transient: true); "
			+ "$o.set($t['Month'].attribute('name'), $n); "
			+ "$o.set($t['Month'].attribute('entries'), list(1, 2).map(i -> {e = new($t['Entry'], transient: true); "
			+ "$e.set($t['Entry'].attribute('amount'), $i * 1.5); $e;})); $o;})}";
		String children = "o -> $o.get($o.type().attribute('entries'))";

		ToolContext context = DiscoverScenario.context(new ModelAccessRightsSecurity(_nobody));
		String answer = TLContextManager.<String, RuntimeException, RuntimeException> inPersonContext(_nobody,
			() -> tool.present(query, null, PresentAs.TREE_TABLE, null, children,
				List.of("tmp.report:Month", "tmp.report:Entry"), null, null, context));

		Presentation shown = tool.shown();
		assertEquals(answer, PresentAs.TREE_TABLE, shown.as());
		assertEquals(answer, 2, shown.objects().size());
		assertEquals(List.of("Month", "Entry"), shown.types().stream().map(t -> t.getName()).toList());
		List<TLObject> entries = TLContextManager.<List<TLObject>, RuntimeException, RuntimeException> inPersonContext(
			_nobody, () -> shown.children(shown.objects().get(0)));
		assertEquals(2, entries.size());
		assertEquals("Entry", entries.get(0).tType().getName());
	}

	/** The answer tells the model that the objects are transient instead of giving an id. */
	public void testAnswerMarksTransientObjects() {
		Recorder tool = new Recorder();

		String answer = presentAs(_nobody, tool, TRANSIENT_ITEMS);

		assertContains("\"" + ReadFilter.TRANSIENT + "\":true", answer.replace(" ", ""));
		assertFalse(answer, answer.contains("\"" + ReadFilter.TID + "\""));
	}

	/** A query creating a stored object is refused, and nothing is stored. */
	public void testCreatingStoredObjectIsRefused() {
		long before = itemCount();
		Recorder tool = new Recorder();

		String answer = presentAs(root(), tool, "list(new(" + ITEM + "))");

		assertTrue(answer, tool._delivered.isEmpty());
		assertContains("transient: true", answer);
		assertEquals(before, itemCount());
	}

	/** A query changing a stored object is refused, and the object keeps its value. */
	public void testChangingStoredObjectIsRefused() {
		TLObject stored = DiscoverScenario.newObject("Item", "name", "stored");
		Recorder tool = new Recorder();

		String answer = presentAs(root(), tool, "{o = \"" + ReadFilter.idOf(stored)
			+ "\".objectResolveKey(); $o.set(" + ITEM_NAME + ", \"changed\"); list($o);}");

		assertTrue(answer, tool._delivered.isEmpty());
		assertContains("transient: true", answer);
		assertEquals("stored", stored.tValueByName("name"));
	}

	/** A query with an effect outside the database is still refused. */
	public void testEffectOutsideDatabaseIsRefused() {
		Recorder tool = new Recorder();

		String answer = presentAs(_nobody, tool, "{log(\"from present\"); " + TRANSIENT_ITEMS + ";}");

		assertTrue(answer, tool._delivered.isEmpty());
		assertContains("log", answer);
	}

	private static String presentAs(Person account, Recorder tool, String query) {
		ToolContext context = DiscoverScenario.context(new ModelAccessRightsSecurity(account));
		return TLContextManager.<String, RuntimeException, RuntimeException> inPersonContext(account,
			() -> tool.present(query, null, null, null, null, null, null, null, context));
	}

	private static long itemCount() {
		TLScriptExecutor.ExecutionResult result = TLScriptExecutor.execute("all(" + ITEM + ").size()", List.of());
		assertTrue(result.getErrorMessage(), result.isSuccess());
		return ((Number) result.getResult()).longValue();
	}

	private static Person root() {
		return PersonManager.getManager().getRoot();
	}

	/**
	 * A {@link PresentTool} that records what it delivers.
	 */
	private static final class Recorder extends PresentTool {

		final List<Presentation> _delivered = new ArrayList<>();

		@Override
		protected String deliver(Presentation presentation, String channel, ToolContext context) {
			_delivered.add(presentation);
			return null;
		}

		Presentation shown() {
			Assert.assertEquals(String.valueOf(_delivered), 1, _delivered.size());
			return _delivered.get(0);
		}
	}

	/**
	 * The model with the test types, the accounts, and the engine's model security.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestPresentToolTransient.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE));
	}
}
