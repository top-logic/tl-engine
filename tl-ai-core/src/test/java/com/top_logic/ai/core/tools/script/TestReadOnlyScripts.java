/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.script;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.ScriptLimitScope;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.agent.TransactionScope;
import com.top_logic.ai.core.message.ToolCall;
import com.top_logic.ai.core.message.ToolResultMessage;
import com.top_logic.ai.core.message.ToolState;
import com.top_logic.ai.core.tools.ToolCatalog;
import com.top_logic.ai.core.tools.present.PresentTool;
import com.top_logic.ai.core.tools.present.Presentation;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolExecutionContext;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.ai.tool.api.ToolSchema;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.util.model.ModelService;

/**
 * Tests what {@code query} and {@code present} accept as a read: the read-only check, and the help a
 * query that does not compile is answered with.
 */
public class TestReadOnlyScripts extends BasicTestCase {

	/**
	 * An effect inside a function's argument is an effect. The engine's own check looks at the
	 * outermost call only, and let both of these run as reads.
	 */
	public void testAnEffectInsideAFunctionIsNoRead() {
		assertNotReadOnly("toString(log('from a read'))");
		assertNotReadOnly("all(`tl.ai.core:Agent`).foreach(a -> $a.delete()).firstElement()");
		assertNotReadOnly("toString(new(`tl.ai.core:Agent`))");
	}

	/** A calendar conversion and a {@code throw} change nothing, and a date question needs them. */
	public void testWhatChangesNothingStaysARead() {
		TLScriptExecutor.compileReadOnly("today().toUserCalendar().withDayAdded(30).toDate()");
		TLScriptExecutor.compileReadOnly("ifElse(1 > 2, throw('never'), 1)");
	}

	/**
	 * A query that does not compile, and one that fails while it runs - a date taken for a calendar -
	 * is answered with the verified reading functions.
	 */
	public void testAFailedQueryGetsTheReadingFunctions() {
		String uncompiled = new QueryTool().query("all(`tl.ai.core:Agent`).frobnicate()", ToolContext.EMPTY);
		String failed = new QueryTool().query("today().withDayAdded(30)", ToolContext.EMPTY);

		assertTrue(uncompiled, uncompiled.startsWith("Error: "));
		assertContains(QueryLanguage.READING, uncompiled);
		assertTrue(failed, failed.startsWith("Error: "));
		assertContains(QueryLanguage.READING, failed);
	}

	/**
	 * A script that cannot be read is answered with the place of the error, counted in the script as
	 * the model sent it, with its leading white space.
	 */
	public void testAnUnreadableQueryNamesThePlace() {
		String query = "\n all(`tl.ai.core:Agent`).size())";
		String queried = new QueryTool().query(query, ToolContext.EMPTY);
		String presented = new TestPresentTool().present(query, null, null, null, null, null, null, null,
			ToolContext.unrestricted());
		String children = new TestPresentTool().present(
			"list(new(`tl.ai.core:Agent`, transient: true))", null, null, null, "\n x -> [])", null, null, null,
			ToolContext.unrestricted());

		assertContains("line 2 column 32: The closing bracket", queried);
		assertContains("line 2 column 32: The closing bracket", presented);
		assertContains("line 2 column 9: The closing bracket", children);
	}

	/**
	 * A script that names an unknown type or function, or fails while it runs, is answered in English
	 * also to a German user, as is the failure of the tool that ran it: the answer of a tool is an
	 * English text.
	 */
	public void testFailuresAreAnsweredInEnglish() {
		for (String script : List.of("all(`no.such.module:Type`)", "noSuchFunction(1)", "today().withDayAdded(30)")) {
			String german = inLocale(Locale.GERMAN, () -> new QueryTool().query(script, ToolContext.EMPTY));
			String english = inLocale(Locale.ENGLISH, () -> new QueryTool().query(script, ToolContext.EMPTY));
			assertEquals(english, german);

			RuntimeException failure = failure(script);
			String user = inLocale(Locale.GERMAN, () -> ExceptionUtil.reason(failure));
			assertFalse("A user reads the own language: " + user, english.contains(user));

			ToolCatalog catalog = new ToolCatalog();
			catalog.register(failingTool(failure));
			ToolResultMessage result = inLocale(Locale.GERMAN,
				() -> catalog.execute(new ToolCall("1", "failing", "{}"), ToolContext.EMPTY));
			assertContains(TLScriptExecutor.messageOf(failure), ((ToolState.Failed) result.state()).error());
		}
	}

	/** A script may fail with a message of its own that has no English text. */
	public void testMessageWithoutEnglishTextIsKept() {
		assertEquals("Nur deutsch", TLScriptExecutor.messageOf(failure("throw(#('Nur deutsch'@de))")));
	}

	private static RuntimeException failure(String script) {
		try {
			TLScriptExecutor.evaluate(TLScriptExecutor.compileReadOnly(script));
		} catch (RuntimeException ex) {
			return ex;
		}
		throw new AssertionError("Must fail: " + script);
	}

	private static Tool failingTool(RuntimeException failure) {
		return new Tool() {
			@Override
			public String name() {
				return "failing";
			}

			@Override
			public String description() {
				return "Fails";
			}

			@Override
			public ToolSchema schema() {
				return new ToolSchema(name(), description(), "{}");
			}

			@Override
			public ToolMode mode() {
				return ToolMode.READ;
			}

			@Override
			public ToolResult execute(Map<String, Object> args, ToolExecutionContext context) {
				throw failure;
			}
		};
	}

	private static <T> T inLocale(Locale locale, Supplier<T> action) {
		ThreadContext context = ThreadContext.getThreadContext();
		Locale before = context.getCurrentLocale();
		context.setCurrentLocale(locale);
		try {
			return action.get();
		} finally {
			context.setCurrentLocale(before);
		}
	}

	/** A query whose result is above the limit for collections fails with a message naming the limit. */
	public void testAQueryOverTheLimitFails() {
		String answer;
		try (ScriptLimitScope limits = ScriptLimitScope.open(null, new ScriptLimitScope.Limits(null, 10, 0, 0))) {
			answer = new QueryTool().query("list(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11)", ToolContext.EMPTY);
		}
		assertTrue(answer, answer.startsWith("Error: "));
		assertContains("exceeds the limit of 10 elements", answer);
	}

	/** A query refused for changing data is told where changes go, and given no cheat sheet. */
	public void testARefusedWriteGetsNoCheatSheet() {
		String answer = new QueryTool().query("all(`tl.ai.core:Agent`).foreach(a -> $a.delete())", ToolContext.EMPTY);

		assertContains("changeData", answer);
		assertFalse(answer, answer.contains(QueryLanguage.READING));
	}

	/**
	 * A run gets the sheet with its first failed query only, whichever tool ran it; a later failure
	 * is told that the sheet came with the first.
	 */
	public void testARunGetsTheSheetOnce() {
		ToolContext run = ToolContext.unrestricted();

		String first = new QueryTool().query("all(`tl.ai.core:Agent`).frobnicate()", run.withToolCallId("1"));
		String second = new QueryTool().query("today().withDayAdded(30)", run.withToolCallId("2"));
		String presented = new TestPresentTool().present("all(`tl.ai.core:Agent`).frobnicate()", null, null, null,
			null, null, null, null, run.withToolCallId("3"));

		assertContains(QueryLanguage.READING, first);
		assertTrue(second, second.startsWith("Error: "));
		assertFalse(second, second.contains(QueryLanguage.READING));
		assertContains("listed with the first failed query", second);
		assertTrue(presented, presented.startsWith("Nothing was presented: the query failed: "));
		assertFalse(presented, presented.contains(QueryLanguage.READING));
	}

	/** A refused write gives no sheet, so the first failed query after it still gets the whole sheet. */
	public void testARefusalLeavesTheSheetToTheFirstFailure() {
		ToolContext run = ToolContext.unrestricted();

		new QueryTool().query("all(`tl.ai.core:Agent`).foreach(a -> $a.delete())", run);
		String failed = new QueryTool().query("all(`tl.ai.core:Agent`).frobnicate()", run);

		assertContains(QueryLanguage.READING, failed);
	}

	/** Another run, and a delegate whose model has not seen the sheet, get the whole sheet again. */
	public void testAnotherRunGetsTheSheetAgain() {
		ToolContext run = ToolContext.unrestricted();
		new QueryTool().query("all(`tl.ai.core:Agent`).frobnicate()", run);

		String delegate = new QueryTool().query("all(`tl.ai.core:Agent`).frobnicate()",
			run.forDelegation(TransactionScope.NOOP));
		String other = new QueryTool().query("all(`tl.ai.core:Agent`).frobnicate()", ToolContext.unrestricted());

		assertContains(QueryLanguage.READING, delegate);
		assertContains(QueryLanguage.READING, other);
	}

	/** A text gets the whole sheet, or the rules alone, where it asks for them. */
	public void testTheSharedTextsReplaceTheirPlaceholders() {
		assertEquals("<sheet>\n" + QueryLanguage.CHEAT_SHEET.strip() + "\n</sheet>",
			QueryLanguage.expand("<sheet>\n" + QueryLanguage.CHEAT_SHEET_PLACEHOLDER + "\n</sheet>"));
		assertEquals("<rules>\n" + QueryLanguage.RULES.strip() + "\n</rules>",
			QueryLanguage.expand("<rules>\n" + QueryLanguage.RULES_PLACEHOLDER + "\n</rules>"));
		assertEquals("no placeholder", QueryLanguage.expand("no placeholder"));
		assertNull(QueryLanguage.expand(null));
	}

	private static void assertNotReadOnly(String script) {
		try {
			TLScriptExecutor.compileReadOnly(script);
			fail("Expected '" + script + "' to be refused as a read.");
		} catch (TLScriptExecutor.NotReadOnly ex) {
			// Expected.
		}
	}

	/** A {@link PresentTool} without a page, for its answer to a failed query. */
	private static final class TestPresentTool extends PresentTool {
		@Override
		protected String deliver(Presentation presentation, String channel, ToolContext context) {
			throw new UnsupportedOperationException("A failed query presents nothing.");
		}
	}

	/** The model and the knowledge base the scripts compile against. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestReadOnlyScripts.class), ModelService.Module.INSTANCE));
	}
}
