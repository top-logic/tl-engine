/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr.config.operations;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.model.search.expr.FunctionCall;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SearchExpressionFactory;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.operations.ArgumentDescriptor;
import com.top_logic.model.search.expr.config.operations.ScriptFunction;
import com.top_logic.model.search.expr.config.operations.TLScriptMethod;
import com.top_logic.model.search.expr.config.operations.UsesSecurity;
import com.top_logic.model.search.expr.interpreter.UpdateSecurity;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.ui.TLScriptDocumentation;

/**
 * Test for {@link UsesSecurity} parameters of TL-Script functions.
 *
 * @see SecurityFlagFunctions
 */
@SuppressWarnings("javadoc")
public class TestUsesSecurity extends AbstractSearchExpressionTest {

	private static final String FUNCTION = SecurityFlagFunctions.PREFIX + "Combine";

	private static final String CALL = FUNCTION + "('a', 3)";

	public void testSecurityEnabledByDefault() throws Exception {
		assertEquals("a:true:3", eval(CALL));
	}

	public void testChainedCall() throws Exception {
		assertEquals("a:true:3", eval("'a'." + FUNCTION + "(3)"));
	}

	public void testNamedArguments() throws Exception {
		assertEquals("a:true:3", eval(FUNCTION + "(count: 3, prefix: 'a')"));
	}

	public void testSecurityDisabledInExpression() throws Exception {
		SearchExpression expr = UpdateSecurity.disableSecurity(search(CALL));
		assertEquals("a:false:3", execute(expr));
	}

	public void testSecurityDisabledInExecutor() throws Exception {
		QueryExecutor executor = QueryExecutor.compile(kb(), model(), search(CALL));
		executor.disableSecurity();
		assertEquals("a:false:3", execute((DisplayContext) null, (TagWriter) null, executor));
	}

	public void testSecurityDisabledInFunction() throws Exception {
		SearchExpression expr = UpdateSecurity.disableSecurity(search("x -> " + FUNCTION + "($x, 3)"));
		assertEquals("b:false:3", execute(expr, "b"));
	}

	public void testFlagIsNoScriptArgument() {
		try {
			search(FUNCTION + "('a', true, 3)");
			fail("The security flag must not be passable as script argument.");
		} catch (Exception ex) {
			// Expected: too many arguments.
		}
		try {
			search(FUNCTION + "(prefix: 'a', " + SecurityFlagFunctions.SECURITY_PARAM + ": true, count: 3)");
			fail("The security flag must not be passable as named script argument.");
		} catch (Exception ex) {
			// Expected: unknown argument.
		}
	}

	public void testDescriptorOmitsFlag() {
		ScriptFunction function = SearchBuilder.getInstance().getFunction(FUNCTION);
		assertNotNull("Function '" + FUNCTION + "' not registered.", function);
		ArgumentDescriptor descriptor = function.descriptor();
		assertEquals(List.of("prefix", "count"), List.copyOf(descriptor.getArgumentNames()));
		assertEquals(2, descriptor.getMaxArgCnt());
	}

	public void testDocumentationOmitsFlag() {
		String doc = TLScriptDocumentation.documentation(DummyDisplayContext.newInstance(), FUNCTION).orElse(null);
		assertNotNull("No documentation for '" + FUNCTION + "'.", doc);
		assertTrue(doc, doc.contains("prefix"));
		assertTrue(doc, doc.contains("count"));
		assertFalse(doc, doc.contains(SecurityFlagFunctions.SECURITY_PARAM));
	}

	public void testNoCompileTimeEvaluation() throws Exception {
		ScriptFunction function = SearchBuilder.getInstance().getFunction(FUNCTION);
		FunctionCall call = (FunctionCall) function.build(null, new SearchExpression[] {
			SearchExpressionFactory.literal("a"),
			SearchExpressionFactory.literal(3.0) });
		assertTrue(call.usesSecurity());
		assertFalse(call.canEvaluateAtCompileTime(new Object[] { "a", 3.0 }));
		assertTrue("A call with other arguments must keep the security flag.",
			call.mapParts(argument -> SearchExpressionFactory.literal("b")).usesSecurity());
		assertFalse("A call with other arguments must keep the security flag.",
			call.withSecurity(false).mapParts(argument -> SearchExpressionFactory.literal("b")).usesSecurity());
		assertTrue("The call itself does not change.", call.usesSecurity());
	}

	public void testNonBooleanFlagRejected() throws Exception {
		try {
			new TLScriptMethod("testSecurityBroken", BrokenFunctions.class.getMethod("broken", String.class));
			fail("A non-boolean security parameter must be rejected.");
		} catch (IllegalArgumentException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(UsesSecurity.class.getSimpleName()));
		}
	}

	/**
	 * Functions with an invalid {@link UsesSecurity} parameter, not registered as TL-Script
	 * functions.
	 */
	public static class BrokenFunctions {

		/**
		 * Function with a {@link UsesSecurity} parameter that is not a <code>boolean</code>.
		 */
		public static String broken(@UsesSecurity String usesSecurity) {
			return usesSecurity;
		}
	}

	public static Test suite() {
		return suite(TestUsesSecurity.class);
	}

}
