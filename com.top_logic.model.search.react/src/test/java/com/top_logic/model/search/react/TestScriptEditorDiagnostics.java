/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.react;

import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.BasicTestCase;

import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests the problems the {@link TLScriptEditorReactControl} marks in the entered script.
 */
@SuppressWarnings("javadoc")
public class TestScriptEditorDiagnostics extends BasicTestCase {

	public void testCorrectScriptHasNoProblem() {
		assertEquals(List.of(), validate("x -> $x.size()"));
		assertEquals(List.of(), validate(" "));
	}

	public void testContentAfterTheEndIsMarked() {
		assertProblem("$x.size())", 1, 10, "Unexpected content after the end of the script.");
	}

	public void testSyntaxErrorIsMarked() {
		assertProblem("n ->\n n.toLowerCase()", 2, 3, "Syntax error: Encountered");
	}

	public void testUnknownCharacterIsMarked() {
		assertProblem("1 +\n  ~2", 2, 3, "Syntax error: Lexical error");
	}

	public void testMalformedHtmlIsMarked() {
		assertProblem("x -> {{{<b>x</i>}}}", 1, 13, "Mismatched tags");
	}

	private static void assertProblem(String script, int line, int column, String message) {
		List<?> problems = validate(script);
		assertEquals(1, problems.size());
		Map<?, ?> problem = (Map<?, ?>) problems.get(0);
		assertEquals(line, problem.get(TLScriptEditorReactControl.DIAGNOSTIC_LINE));
		assertEquals(column, problem.get(TLScriptEditorReactControl.DIAGNOSTIC_COL));
		assertContains(message, (String) problem.get(TLScriptEditorReactControl.DIAGNOSTIC_MESSAGE));
	}

	private static List<?> validate(String script) {
		InspectedEditor editor = new InspectedEditor();
		editor.executeCommand(TLScriptEditorReactControl.CMD_VALIDATE,
			Map.of(TLScriptEditorReactControl.ARG_TEXT, script));
		return editor.problems();
	}

	/** An editor whose problems a test can read. */
	private static class InspectedEditor extends TLScriptEditorReactControl {

		InspectedEditor() {
			super(new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")), "",
				false, List.of());
		}

		List<?> problems() {
			return (List<?>) getState(DIAGNOSTICS);
		}
	}

	public static Test suite() {
		return TLTestSetup.createTLTestSetup(TestScriptEditorDiagnostics.class);
	}

}
