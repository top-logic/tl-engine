/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLType;
import com.top_logic.model.impl.generated.TlModelFactory;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.GenericMethod;
import com.top_logic.model.search.expr.IfElse;
import com.top_logic.model.search.expr.Literal;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SearchExpressionFactory;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.ui.TLScriptDocumentation;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;

/**
 * Test of the parameters and results of a TL-Script function implemented by a static Java method: a
 * function as argument, the context of the call, any number of arguments, a method building the
 * expression, and the type of the result.
 *
 * @see CallExampleFunctions
 */
@SuppressWarnings("javadoc")
public class TestStaticScriptFunctions extends AbstractSearchExpressionTest {

	public void testFunctionArgument() throws Exception {
		assertEquals("The numbers of the script are converted in both directions.", 12.0,
			eval("testCallSum(list(1, 2, 3), x -> $x * 2)"));
		assertEquals("The function accesses the variables of the script.", 36.0,
			eval("f -> { g = 10; testCallSum(list(1, 2, 3), x -> $x + $f + $g); }", Double.valueOf(0)));
		assertEquals("A function in a variable.", 6.0,
			eval("f -> testCallSum(list(1, 2, 3), $f)", execute(search("x -> $x"))));
		assertEquals("A value is a constant function.", 15.0, eval("testCallSum(list(1, 2, 3), 5)"));
		assertEquals(6.0, eval("testCallSum(mapping: x -> $x, values: list(1, 2, 3))"));
	}

	public void testFunctionResultConversion() throws Exception {
		try {
			eval("testCallSum(list(1), x -> 'text')");
			fail("A number is required.");
		} catch (TopLogicException ex) {
			assertEquals(
				I18NConstants.ERROR_WRONG_ARGUMENT_RESULT__FUN_ARG_EXPECTED_VAL.fill("testCallSum", "mapping",
					"Number", "text"),
				ex.getErrorKey());
		}
	}

	public void testOptionalFunction() throws Exception {
		assertEquals("no function", eval("testCallApplyOptional(1)"));
		assertEquals("no function", eval("testCallApplyOptional(1, null)"));
		assertEquals(2.0, eval("testCallApplyOptional(1, x -> $x + 1)"));
		assertNull(eval("testCallApplyOptional(1, x -> null)"));
	}

	public void testBiFunctionArgument() throws Exception {
		assertEquals("abc", eval("testCallCombine(list('a', 'b', 'c'), a -> b -> $a + $b)"));
		assertEquals(3.0, eval("testCallCombine(list(1, 2, 3), a -> b -> $b)"));
	}

	public void testPredicateArgument() throws Exception {
		assertEquals(list(2.0, 3.0), eval("testCallSelect(list(1, 2, 3), x -> $x > 1)"));
		assertEquals("A result is interpreted as in a condition.", list("a"),
			eval("testCallSelect(list('a', '', null), x -> $x)"));
		assertEquals(list("a"), eval("testCallSelect('a', x -> true)"));
	}

	public void testErrorInFunction() throws Exception {
		Throwable direct = failure("(x -> throw('Problem ' + $x))(1)");
		for (String call : List.of(
			"testCallSum(list(1), x -> throw('Problem ' + $x))",
			"testCallCombine(list(1, 2), a -> b -> throw('Problem ' + $a))",
			"testCallSelect(list(1), x -> throw('Problem ' + $x))")) {
			Throwable failure = failure(call);
			assertEquals(call, direct.getClass(), failure.getClass());
			assertEquals(call, ((TopLogicException) direct).getErrorKey(), ((TopLogicException) failure).getErrorKey());
		}
	}

	public void testReadDeniedInFunction() throws Exception {
		for (String call : List.of(
			"testCallSum(list(1), x -> testCallDenied())",
			"testCallCombine(list(1, 2), a -> b -> testCallDenied())",
			"testCallSelect(list(1), x -> testCallDenied())")) {
			SearchExpression expr = search(call);
			assertReadDenied(() -> execute(expr));
		}
	}

	private static Throwable failure(String script) throws Exception {
		SearchExpression expr = search(script);
		try {
			execute(expr);
		} catch (RuntimeException ex) {
			return ex;
		}
		throw new AssertionError("Must fail: " + script);
	}

	public void testCompileTimeEvaluation() throws Exception {
		assertInstanceof(compile("testCallSum(list(1, 2), 5)"), Literal.class);
		assertInstanceof(compile("testCallSum(list(1, 2), x -> $x)"), TLScriptMethod.class);

		TLScriptMethod call = (TLScriptMethod) search("testCallSum(null, null)");
		assertTrue(call.canEvaluateAtCompileTime(new Object[] { list(), null }));
		assertFalse(call.canEvaluateAtCompileTime(new Object[] { list(), search("x -> $x") }));
	}

	public void testContextParameter() throws Exception {
		assertEquals("a:true", eval("testCallContext('a')"));
		assertInstanceof("There is no context at compile time.", compile("testCallContext('a')"),
			TLScriptMethod.class);
		ArgumentDescriptor descriptor = SearchBuilder.getInstance().getBuilder("testCallContext").descriptor();
		assertEquals(List.of("prefix"), List.copyOf(descriptor.getArgumentNames()));
	}

	public void testVarArgs() throws Exception {
		assertEquals("a", eval("testCallJoin('a')"));
		assertEquals("a-b-c", eval("testCallJoin('a', 'b', 'c')"));
		assertEquals("a-1-c", eval("'a'.testCallJoin(1, 'c')"));
		assertEquals("a+b", eval("testCallJoin(separator: '+', 'a', 'b')"));
		assertEquals("a+b", eval("testCallJoin('a', 'b', separator: '+')"));
		assertEquals("a+b", eval("testCallJoin(first: 'a', 'b', separator: '+')"));

		assertEquals(list(), eval("testCallValues()"));
		assertEquals(list(1.0, null, "x"), eval("testCallValues(1, null, 'x')"));
		assertInstanceof(compile("testCallJoin('a', 'b')"), Literal.class);
	}

	public void testInvalidVarArgs() throws Exception {
		assertInvalid(I18NConstants.ERROR_MANDATORY_ARGUMENT__ARG_EXPR.fill("first", "testCallJoin"),
			"testCallJoin(separator: '+')");
		assertInvalid(I18NConstants.ERROR_AMBIGUOUS_ARGUMENT__FUN_NAME.fill("testCallJoin", "first"),
			"testCallJoin('a', first: 'b')");
		assertInvalid(I18NConstants.ERROR_NO_SUCH_NAMED_ARGUMENT__FUN_NAME_AVAIL.fill("testCallJoin", "parts",
			List.of("separator", "first")), "testCallJoin('a', parts: 'b')");
		assertInvalid(I18NConstants.ERROR_NO_NAMED_ARGUMENTS__FUN_NAME.fill("testCallValues", "values"),
			"testCallValues(values: 'b')");
	}

	public void testExpressionResult() throws Exception {
		int before = CallExampleFunctions._builds;
		SearchExpression expr = search("x -> testCallChoose($x, throw('Not evaluated.'))");
		assertEquals("Called when the script is compiled.", before + 1, CallExampleFunctions._builds);
		assertEquals("a", execute(expr, "a"));
		assertEquals("a", execute(expr, "a"));
		assertEquals("Not called when it is evaluated.", before + 1, CallExampleFunctions._builds);

		assertEquals("b", eval("testCallChoose('a', 'b', false)"));
		assertEquals("b", eval("testCallChoose(condition: false, first: 'a', second: 'b')"));
		assertEquals("c", eval("testCallSequence('a', 'b', 'c')"));

		assertInvalid("testCallChoose", "x -> testCallChoose('a', 'b', $x)");
	}

	public void testExpressionType() throws Exception {
		TLScriptMethod.Builder anyType = (TLScriptMethod.Builder) SearchBuilder.getInstance().getBuilder(
			"testCallChoose");
		assertNull(anyType.getId());
		assertEquals(SearchExpression.class, anyType.getExpressionType());

		TLScriptMethod.Builder ifElse = builder("ifElse");
		assertNull("Identified by the type of the expression.", ifElse.getId());
		assertEquals(IfElse.class, ifElse.getExpressionType());
		SearchExpression[] args = { literal(true), literal("a"), literal("b") };
		assertInstanceof(ifElse.build(null, args), IfElse.class);

		TLScriptMethod.Builder call =
			(TLScriptMethod.Builder) SearchBuilder.getInstance().getBuilder("testCallJoin");
		assertEquals(TLScriptMethod.class, call.getExpressionType());
		assertNotNull(call.getId());
	}

	public void testInvalidMethods() throws Exception {
		assertRejected("contextOfBuild", EvalContext.class);
		assertRejected("securityOfBuild", UsesSecurity.class);
		assertRejected("valueOfBuild", SearchExpression.class);
		assertRejected("effectOfBuild", SideEffectFree.class);
		assertRejected("operationOfBuild", RequiresOperation.class);
	}

	private static void assertRejected(String method, Class<?> reason) throws Exception {
		try {
			builder(method);
			fail("Must be rejected: " + method);
		} catch (IllegalArgumentException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(reason.getSimpleName()));
		}
	}

	public void testResultType() throws Exception {
		TLClass type = TlModelFactory.getTLClassType();
		assertEquals(TLModelUtil.findType("tl.core:Integer"), resultType("testCallSum", type, null));
		assertEquals(TLModelUtil.findType("tl.core:String"), resultType("testCallJoin", null, null));
		assertNull(resultType("testCallApplyOptional", type, null));

		assertEquals("Type variable of a list.", type, resultType("testCallSelect", type, null));
		assertEquals("Type variable of a wildcard.", type, resultType("testCallFirst", type));
		assertEquals("Type variable of variable arguments.", type, resultType("testCallValues", type, null));
		assertNull(resultType("testCallSelect", null, type));
		assertNull("No arguments.", resultType("testCallValues"));
	}

	private static TLType resultType(String function, TLType... argumentTypes) throws Exception {
		SearchExpression[] args = new SearchExpression[argumentTypes.length];
		Arrays.fill(args, literal(null));
		SearchExpression call = SearchBuilder.getInstance().getBuilder(function).build(null, args);
		return ((GenericMethod) call).getType(Arrays.asList(argumentTypes));
	}

	public void testDocumentation() {
		assertDocumentation("testCallSum", "Function", "mapping");
		assertDocumentation("testCallSelect", "Function", "test");
		assertDocumentation("testCallJoin", "String...", "separator");
		assertDocumentation("testCallChoose", "Object", "condition");
	}

	private static void assertDocumentation(String function, String... expected) {
		String doc =
			TLScriptDocumentation.documentation(DummyDisplayContext.newInstance(), function).orElseThrow();
		for (String text : expected) {
			assertTrue(doc, doc.contains(text));
		}
		assertFalse(doc, doc.contains("SearchExpression"));
		assertFalse(doc, doc.contains("java."));
		assertFalse(doc, doc.contains("Predicate"));
	}

	private static SearchExpression compile(String script) throws Exception {
		return QueryExecutor.compile(kb(), model(), search(script)).getSearch();
	}

	private static SearchExpression literal(Object value) {
		return SearchExpressionFactory.literal(value);
	}

	private static void assertInvalid(Object problem, String script) {
		try {
			search(script);
			fail("Must be rejected: " + script);
		} catch (Exception ex) {
			String text = String.valueOf(problem);
			for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
				if (String.valueOf(cause.getMessage()).contains(text)
					|| cause instanceof I18NFailure failure
						&& String.valueOf(failure.getErrorKey()).contains(text)) {
					return;
				}
			}
			throw new AssertionError("Unexpected problem in '" + script + "', expected: " + problem, ex);
		}
	}

	private static TLScriptMethod.Builder builder(String method) throws Exception {
		TLScriptMethod.Builder.Config config = (TLScriptMethod.Builder.Config) TypedConfiguration
			.createConfigItemForImplementationClass(TLScriptMethod.Builder.class);
		config.setName("test_" + method);
		config.setMethod(Unregistered.class.getName() + TLScriptMethod.Builder.METHOD_SEPARATOR + method);
		return new TLScriptMethod.Builder(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
	}

	/**
	 * Methods not registered as TL-Script functions.
	 */
	public static class Unregistered {

		public static IfElse ifElse(@Mandatory SearchExpression condition, @Mandatory SearchExpression then,
				SearchExpression otherwise) {
			return SearchExpressionFactory.ifElse(condition, then, otherwise);
		}

		@SuppressWarnings("unused")
		public static SearchExpression contextOfBuild(EvalContext context) {
			return null;
		}

		@SuppressWarnings("unused")
		public static SearchExpression securityOfBuild(@UsesSecurity boolean security) {
			return null;
		}

		@SuppressWarnings("unused")
		public static SearchExpression valueOfBuild(Function<Object, Object> value) {
			return null;
		}

		@SideEffectFree
		public static SearchExpression effectOfBuild() {
			return null;
		}

		@RequiresOperation(FunctionOperations.ADMINISTRATION)
		public static SearchExpression operationOfBuild() {
			return null;
		}
	}

	public static Test suite() {
		return suite(TestStaticScriptFunctions.class);
	}

}
