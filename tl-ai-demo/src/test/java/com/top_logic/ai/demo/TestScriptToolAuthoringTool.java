/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo;

import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.basic.config.PropertyDescriptorConfig;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.ai.core.tools.authoring.ScriptToolAuthoringTool;
import com.top_logic.ai.core.tools.authoring.ScriptToolStore;
import com.top_logic.ai.core.tools.authoring.messages.ScriptToolDetail;
import com.top_logic.ai.core.tools.authoring.ScriptToolStore.ParamSpec;
import com.top_logic.ai.core.tools.registry.ScriptToolFactory.ScriptToolConfig;
import com.top_logic.util.model.ModelService;

/**
 * Tests for {@link ScriptToolStore} and {@code ScriptToolAuthoringTool}.
 */
public class TestScriptToolAuthoringTool extends BasicTestCase {

	private static ToolRegistryService.Config<?> newRegistryConfig() {
		return TypedConfiguration.newConfigItem(ToolRegistryService.Config.class);
	}

	public void testCreateAndReadBack() {
		ScriptToolStore store = new ScriptToolStore(newRegistryConfig());

		store.create("greet", "Greet", "Greets a person by name.",
			List.of(stringParam("name", "Who to greet")),
			"\"Hello \" + $name", "READ", true, null, false);

		ScriptToolConfig created = store.get("greet");
		assertNotNull("tool must exist after create", created);
		assertEquals("greet", created.getName());
		assertEquals(1, created.getParameters().getProperties().size());
		assertNotNull(created.getParameters().getProperties().get("name"));

		List<ScriptToolConfig> all = store.list();
		assertEquals(1, all.size());
	}

	public void testDuplicateNameRejected() {
		ScriptToolStore store = new ScriptToolStore(newRegistryConfig());
		store.create("dup", "Dup", "d", List.of(), "1", "READ", true, null, false);
		try {
			store.create("dup", "Dup", "d", List.of(), "1", "READ", true, null, false);
			fail("expected duplicate-name rejection");
		} catch (IllegalArgumentException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("already exists"));
		}
	}

	public void testBadParameterTypeRejected() {
		ScriptToolStore store = new ScriptToolStore(newRegistryConfig());
		try {
			store.create("bad", "Bad", "d",
				List.of(new ParamSpec("x", null, "no.such:Type", "", true, false, null, null)),
				"$x", "READ", true, null, false);
			fail("expected unresolvable-type rejection");
		} catch (IllegalArgumentException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("no.such:Type"));
		}
		try {
			store.create("bad", "Bad", "d",
				List.of(new ParamSpec("x", "no.such.JavaType", null, "", true, false, null, null)),
				"$x", "READ", true, null, false);
			fail("expected unresolvable-type rejection");
		} catch (IllegalArgumentException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("no.such.JavaType"));
		}
	}

	public void testUnparseableScriptRejected() {
		ScriptToolStore store = new ScriptToolStore(newRegistryConfig());
		try {
			store.create("broken", "Broken", "d", List.of(), "this is ( not valid", "READ", true, null, false);
			fail("expected script-parse rejection");
		} catch (IllegalArgumentException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().toLowerCase().contains("script"));
		}
	}

	/** The commit message expression is authored, kept by an update that omits it, and removed by an empty one. */
	public void testCommitMessageIsAuthored() {
		ScriptToolStore store = new ScriptToolStore(newRegistryConfig());
		store.create("greet", "Greet", "d",
			List.of(stringParam("name", "Who to greet")),
			"\"Hello \" + $name", "DATA_WRITE", true, "\"Greeted \" + $name", false);
		assertEquals("\"Greeted \" + $name", ScriptToolStore.commitMessageOf(store.get("greet")));

		store.update("greet", null, "new description", null, null, null, null, null, null);
		assertEquals("kept", "\"Greeted \" + $name", ScriptToolStore.commitMessageOf(store.get("greet")));

		store.update("greet", null, null, null, null, null, null, "", null);
		assertNull("removed", store.get("greet").getCommitMessage());
	}

	/** The confirmation of every call is authored, shown, kept by an update that omits it, and switched on by one. */
	public void testConfirmEveryCallIsAuthored() {
		ToolRegistryService.Config<?>[] holder = { newRegistryConfig() };
		ScriptToolAuthoringTool tool = new ScriptToolAuthoringTool(() -> holder[0], cfg -> holder[0] = cfg);
		tool.createScriptTool("ping", "Ping", "d", List.of(), "1", "READ", null, null, null, null);
		tool.createScriptTool("send", "Send", "d", List.of(), "1", "READ", null, null, null, Boolean.TRUE);
		assertFalse(new ScriptToolStore(holder[0]).get("ping").getConfirmEveryCall());
		assertTrue(new ScriptToolStore(holder[0]).get("send").getConfirmEveryCall());
		String shown = tool.getScriptTool("send", null);
		assertTrue(shown, shown.contains("\"" + ScriptToolDetail.CONFIRM_EVERY_CALL__PROP + "\":true"));

		tool.updateScriptTool("send", null, "new description", null, null, null, null, null, null, null);
		assertTrue("kept", new ScriptToolStore(holder[0]).get("send").getConfirmEveryCall());

		tool.updateScriptTool("ping", null, null, null, null, null, null, null, null, Boolean.TRUE);
		assertTrue("switched on", new ScriptToolStore(holder[0]).get("ping").getConfirmEveryCall());
	}

	/** An agent cannot switch the confirmation off; another change of the refused call is not made either. */
	public void testConfirmEveryCallIsNotSwitchedOff() {
		ToolRegistryService.Config<?>[] holder = { newRegistryConfig() };
		ScriptToolAuthoringTool tool = withConfirmedSend(holder);

		String answer = tool.updateScriptTool("send", null, null, null, "2", null, null, null, null, Boolean.FALSE);

		assertRefusedForAPerson(answer);
		assertTrue(new ScriptToolStore(holder[0]).get("send").getConfirmEveryCall());
		assertEquals("1", implementationOf(holder[0], "send"));
	}

	/** <code>false</code> for a tool that does not have the setting changes nothing about it. */
	public void testUpdateOfAToolWithoutConfirmation() {
		ToolRegistryService.Config<?>[] holder = { newRegistryConfig() };
		ScriptToolAuthoringTool tool = withConfirmedSend(holder);
		tool.createScriptTool("ping", "Ping", "d", List.of(), "1", "READ", null, null, null, null);

		String answer = tool.updateScriptTool("ping", null, null, null, "2", null, null, null, null, Boolean.FALSE);

		assertTrue(answer, answer.contains("\"success\":true"));
		assertEquals("2", implementationOf(holder[0], "ping"));
	}

	/** A changed script and mode leave the confirmation as it is. */
	public void testAChangedScriptKeepsTheConfirmation() {
		ToolRegistryService.Config<?>[] holder = { newRegistryConfig() };
		ScriptToolAuthoringTool tool = withConfirmedSend(holder);

		tool.updateScriptTool("send", null, null, null, "2", "DATA_WRITE", null, null, null, null);

		assertEquals("2", implementationOf(holder[0], "send"));
		assertTrue(new ScriptToolStore(holder[0]).get("send").getConfirmEveryCall());
	}

	/** Neither deleting the tool nor creating it again gets rid of the confirmation. */
	public void testAConfirmedToolIsNotReplaced() {
		ToolRegistryService.Config<?>[] holder = { newRegistryConfig() };
		ScriptToolAuthoringTool tool = withConfirmedSend(holder);

		assertRefusedForAPerson(tool.deleteScriptTool("send", null));
		String again = tool.createScriptTool("send", "Send", "d", List.of(), "1", "READ", null, null, null, null);
		assertTrue(again, again.contains("already exists"));

		assertTrue(new ScriptToolStore(holder[0]).get("send").getConfirmEveryCall());
	}

	/** A tool of the same name in another factory demands the confirmation, too. */
	public void testANamesakeInAnotherFactory() {
		ToolRegistryService.Config<?>[] holder = { newRegistryConfig() };
		ScriptToolAuthoringTool tool = withConfirmedSend(holder);

		String without = tool.createScriptTool("send", "Send", "d", List.of(), "1", "READ", null, "other", null, null);
		assertTrue(without, without.contains("custom.send"));
		assertNull(new ScriptToolStore(holder[0], "other").get("send"));

		tool.createScriptTool("send", "Send", "d", List.of(), "1", "READ", null, "other", null, Boolean.TRUE);
		assertTrue(new ScriptToolStore(holder[0], "other").get("send").getConfirmEveryCall());
	}

	/** An authoring tool on the given configuration, with a tool "send" whose every call is confirmed. */
	private static ScriptToolAuthoringTool withConfirmedSend(ToolRegistryService.Config<?>[] holder) {
		ScriptToolAuthoringTool tool = new ScriptToolAuthoringTool(() -> holder[0], cfg -> holder[0] = cfg);
		tool.createScriptTool("send", "Send", "d", List.of(), "1", "READ", null, null, null, Boolean.TRUE);
		return tool;
	}

	private static void assertRefusedForAPerson(String answer) {
		assertFalse(answer, answer.contains("\"success\":true"));
		assertTrue(answer, answer.contains("Only a person can change that"));
		assertTrue(answer, answer.contains("ToolRegistryService"));
	}

	private static String implementationOf(ToolRegistryService.Config<?> config, String name) {
		return com.top_logic.model.search.expr.config.ExprFormat.INSTANCE
			.getSpecification(new ScriptToolStore(config).get(name).getImplementation());
	}

	public void testUpdateReplacesFields() {
		ScriptToolStore store = new ScriptToolStore(newRegistryConfig());
		store.create("calc", "Calc", "old", List.of(), "1", "READ", true, null, false);

		store.update("calc", null, "new description", null, "2", null, null, null, null);

		ScriptToolConfig updated = store.get("calc");
		assertNotNull(updated);
		assertEquals("2", com.top_logic.model.search.expr.config.ExprFormat.INSTANCE
			.getSpecification(updated.getImplementation()));
		assertEquals("label preserved", "Calc",
			com.top_logic.ai.core.tools.registry.ToolDescriptions.englishPlainText(updated.getLabel()));
		assertNull("parameters preserved (still none)", updated.getParameters());
		assertEquals("mode preserved", "READ", updated.getMode().name());
	}

	public void testUpdateMissingRejected() {
		ScriptToolStore store = new ScriptToolStore(newRegistryConfig());
		try {
			store.update("ghost", null, "x", null, null, null, null, null, null);
			fail("expected missing-tool rejection");
		} catch (IllegalArgumentException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("ghost"));
		}
	}

	public void testDelete() {
		ScriptToolStore store = new ScriptToolStore(newRegistryConfig());
		store.create("temp", "Temp", "d", List.of(), "1", "READ", true, null, false);
		store.delete("temp");
		assertNull("tool must be gone after delete", store.get("temp"));
	}

	public void testDeleteMissingRejected() {
		ScriptToolStore store = new ScriptToolStore(newRegistryConfig());
		try {
			store.delete("ghost");
			fail("expected missing-tool rejection");
		} catch (IllegalArgumentException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("ghost"));
		}
	}

	public void testToolCreateGetListDeleteJson() {
		ToolRegistryService.Config<?>[] holder = { newRegistryConfig() };
		ScriptToolAuthoringTool tool = new ScriptToolAuthoringTool(
			() -> holder[0],
			cfg -> holder[0] = cfg);

		String create = tool.createScriptTool("greet", "Greet", "Greets by name.",
			List.of(stringParam("name", "who")),
			"\"Hello \" + $name", "READ", Boolean.TRUE, null, null, null);
		assertTrue("create should succeed: " + create, create.contains("\"success\":true"));
		assertTrue("create should mention activation: " + create, create.toLowerCase().contains("activated"));

		String get = tool.getScriptTool("greet", null);
		assertTrue("get should expose the script body: " + get, get.contains("Hello"));
		assertTrue("get should report existence: " + get, get.contains("\"exists\":true"));

		String list = tool.listScriptTools(null);
		assertTrue("list should include the tool: " + list, list.contains("greet"));

		String delete = tool.deleteScriptTool("greet", null);
		assertTrue("delete should succeed: " + delete, delete.contains("\"success\":true"));
		assertTrue("tool gone after delete", tool.getScriptTool("greet", null).contains("\"exists\":false"));
	}

	public void testUpdateMissingListsExistingNames() {
		ScriptToolStore store = new ScriptToolStore(newRegistryConfig());
		store.create("summarize_event_budgets", "X", "d", List.of(), "1", "READ", true, null, false);
		try {
			store.update("wrong-name", null, "x", null, null, null, null, null, null);
			fail("expected missing-tool rejection");
		} catch (IllegalArgumentException ex) {
			assertTrue("message should list existing names: " + ex.getMessage(),
				ex.getMessage().contains("summarize_event_budgets"));
		}
	}

	public void testOptionalParameterDefaultRoundTrips() {
		ScriptToolStore store = new ScriptToolStore(newRegistryConfig());
		store.create("greetCustom", "Greet", "d",
			List.of(new ParamSpec("currency", "String", null, "currency symbol", false, false, "\u20ac", null)),
			"$currency", "READ", true, null, false);

		ScriptToolConfig cfg = store.get("greetCustom");
		assertNotNull(cfg);
		assertEquals("default value must be stored", "\u20ac",
			cfg.getParameters().getProperties().get("currency").getDefault());
	}

	public void testInvalidDefaultValueRejected() {
		ScriptToolStore store = new ScriptToolStore(newRegistryConfig());
		try {
			store.create("bad", "B", "d",
				List.of(new ParamSpec("x", "int", null, "", false, false, "not a number", null)),
				"$x", "READ", true, null, false);
			fail("expected invalid-default rejection");
		} catch (IllegalArgumentException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("not a number"));
		}
	}

	/** A list of a value type other than texts is refused with what a list may hold. */
	public void testListOfNumbersRejected() {
		ScriptToolStore store = new ScriptToolStore(newRegistryConfig());
		try {
			store.create("bad", "B", "d",
				List.of(new ParamSpec("x", "int", null, "", false, true, null, null)),
				"$x", "READ", true, null, false);
			fail("expected list rejection");
		} catch (IllegalArgumentException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(ParamSpec.OBJECT_TYPE));
		}
	}

	/** A file parameter and a list of files are stored by their type alone, and reported as written. */
	public void testFileParameterRoundTrips() {
		ToolRegistryService.Config<?>[] holder = { newRegistryConfig() };
		ScriptToolAuthoringTool tool = new ScriptToolAuthoringTool(
			() -> holder[0],
			cfg -> holder[0] = cfg);

		tool.createScriptTool("countBytes", "Count", "Counts the bytes of a file.",
			List.of(new ParamSpec("file", ParamSpec.FILE_TYPE, null, "the file", true, false, null, null),
				new ParamSpec("others", ParamSpec.FILE_TYPE, null, "more files", false, true, null, null)),
			"binarySize($file)", "READ", Boolean.TRUE, null, null, null);

		Map<String, PropertyDescriptorConfig> properties =
			new ScriptToolStore(holder[0]).get("countBytes").getParameters().getProperties();
		assertEquals(BinaryData.class, properties.get("file").getType());
		assertEquals(List.class, properties.get("others").getType());
		assertEquals(BinaryData.class, properties.get("others").getElementType());

		String detail = tool.getScriptTool("countBytes", null);
		assertEquals(detail, 3, detail.split("\"type\":\"" + ParamSpec.FILE_TYPE + "\"", -1).length);
		assertTrue(detail, detail.contains("\"multiple\":true"));
	}

	/** An options function must name an existing function class. */
	public void testUnknownOptionsRejected() {
		ScriptToolStore store = new ScriptToolStore(newRegistryConfig());
		try {
			store.create("bad", "B", "d",
				List.of(new ParamSpec("x", "String", null, "", false, false, null, "no.such.Options")),
				"$x", "READ", true, null, false);
			fail("expected options rejection");
		} catch (IllegalArgumentException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("no.such.Options"));
		}
	}

	public void testListScriptToolFactories() {
		ToolRegistryService.Config<?>[] holder = { newRegistryConfig() };
		ScriptToolAuthoringTool tool = new ScriptToolAuthoringTool(
			() -> holder[0],
			cfg -> holder[0] = cfg);

		assertFalse("no factories expected before any tool is created: " + tool.listScriptToolFactories(),
			tool.listScriptToolFactories().contains("events"));

		tool.createScriptTool("greet", "Greet", "Greets by name.",
			List.of(), "\"hi\"", "READ", Boolean.TRUE, "custom", null, null);
		tool.createScriptTool("findOverdueInvoices", "Find", "Finds overdue invoices.",
			List.of(), "1", "READ", Boolean.TRUE, "events", null, null);

		String list = tool.listScriptToolFactories();
		assertTrue("custom factory must be listed: " + list, list.contains("custom"));
		assertTrue("events factory must be listed: " + list, list.contains("events"));
	}

	public void testListScriptToolFactoriesExcludesEmptyFactory() {
		ToolRegistryService.Config<?>[] holder = { newRegistryConfig() };
		ScriptToolAuthoringTool tool = new ScriptToolAuthoringTool(
			() -> holder[0],
			cfg -> holder[0] = cfg);

		tool.createScriptTool("temp", "Temp", "d", List.of(), "1", "READ", Boolean.TRUE, "reporting", null, null);
		tool.deleteScriptTool("temp", "reporting");

		assertFalse("a factory with no remaining tools must not be listed: " + tool.listScriptToolFactories(),
			tool.listScriptToolFactories().contains("reporting"));
	}

	private static ParamSpec stringParam(String name, String description) {
		return new ParamSpec(name, "String", null, description, true, false, null, null);
	}

	public static Test suite() {
		BasicRuntimeModule<?>[] modules = {
			SearchBuilder.Module.INSTANCE,
			ModelService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE,
		};
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(new TestSuite(TestScriptToolAuthoringTool.class), modules));
	}
}
