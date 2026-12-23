/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.ui;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.layout.form.CheckException;
import com.top_logic.model.search.expr.query.ModelReferences;
import com.top_logic.model.search.ui.ModelReferenceChecker;

/**
 * Test for {@link ModelReferenceChecker}, which reports a script that parses but cannot be
 * compiled against the application.
 */
@SuppressWarnings("javadoc")
public class TestModelReferenceChecker extends AbstractSearchExpressionTest {

	public void testWellFormedScriptPasses() throws Exception {
		ModelReferences.checkModelElements(parse("p -> null"));
	}

	public void testUnboundVariableIsReported() throws Exception {
		assertRejected("p -> $f");
	}

	public void testUnknownFunctionIsReported() throws Exception {
		assertRejected("p -> noSuchFunction($p)");
	}

	public void testUnknownTypeIsReported() throws Exception {
		assertRejected("p -> all(`no.such:Type`)");
	}

	public void testConstraintAcceptsItsVariables() throws Exception {
		ModelReferenceChecker checker = new ModelReferenceChecker(() -> List.of("a", "b"));
		assertTrue(checker.check(parse("$a")));
		assertTrue(checker.check(parse("x -> $b")));
		try {
			checker.check(parse("$c"));
			fail("A variable the constraint does not know must be rejected.");
		} catch (CheckException ex) {
			assertNotNull(ex.getMessage());
		}
	}

	public void testConstraintWithoutVariablesRejectsFreeVariable() throws Exception {
		try {
			ModelReferenceChecker.INSTANCE.check(parse("$a"));
			fail("A free variable must be rejected.");
		} catch (CheckException ex) {
			assertNotNull(ex.getMessage());
		}
	}

	private static void assertRejected(String script) throws Exception {
		try {
			ModelReferences.checkModelElements(parse(script));
			fail("The script must be rejected: " + script);
		} catch (I18NRuntimeException ex) {
			assertNotNull(ex.getErrorKey());
		}
	}

	public static Test suite() {
		return suite(TestModelReferenceChecker.class);
	}

}
