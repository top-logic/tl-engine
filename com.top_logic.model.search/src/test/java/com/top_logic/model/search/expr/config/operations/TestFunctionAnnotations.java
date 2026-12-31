/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import static com.top_logic.model.search.expr.config.operations.AnnotatedFunctions.*;

import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

import junit.framework.Test;

import test.com.top_logic.knowledge.wrap.person.TestPerson;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLType;
import com.top_logic.model.impl.generated.TlModelFactory;
import com.top_logic.model.search.expr.CallReference;
import com.top_logic.model.search.expr.FunctionCall;
import com.top_logic.model.search.expr.Literal;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SideEffect;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;

/**
 * Test of the annotations of a static method published as TL-Script function: {@link CallDependent},
 * {@link Unfiltered}, {@link ResultType}, a named parameter, and the {@link CallReference} in a message.
 *
 * @see AnnotatedFunctions
 */
@SuppressWarnings("javadoc")
public class TestFunctionAnnotations extends AbstractSearchExpressionTest {

	private static final String TYPE = "TestHandlersByExpression:Notifier";

	private Person _user;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_user = inTransaction(() -> TestPerson.createPerson("annotationUser"));
	}

	@Override
	protected void tearDown() throws Exception {
		inTransaction(() -> {
			_user.tDelete();
			return null;
		});
		_user = null;
		super.tearDown();
	}

	@Override
	protected boolean checksSecurity() {
		return true;
	}

	public void testCheckOfCall() throws Exception {
		assertEquals("a", eval("testMarkDepending('a')"));
		assertEquals("Only a literal is refused.", INVALID, eval("x -> testMarkDepending($x)", INVALID));
		try {
			search("testMarkDepending('" + INVALID + "')");
		} catch (Exception ex) {
			return;
		}
		fail("The call must be refused when it is compiled.");
	}

	public void testSideEffectOfCall() throws Exception {
		FunctionCall free = (FunctionCall) search("testMarkDepending('a')");
		assertTrue(free.isSideEffectFree());

		FunctionCall effect = (FunctionCall) search("testMarkDepending('" + EFFECT + "')");
		assertFalse(effect.isSideEffectFree());
		assertEquals(SideEffect.OUTSIDE, effect.getSideEffect());
	}

	public void testCompileTimeEvaluationOfCall() throws Exception {
		assertInstanceof(compile("testMarkDepending('" + CONSTANT + "')"), Literal.class);
		assertInstanceof(compile("testMarkDepending('a')"), FunctionCall.class);
		assertInstanceof(compile("testMarkRestricted('" + CONSTANT + "')"), FunctionCall.class);
	}

	public void testComputedResult() throws Exception {
		assertNull("A computed null is a result.", execute(search("testMarkDepending('" + COMPUTED + "')")));
		assertEquals(COMPUTED, execute(search("x -> testMarkDepending($x)"), COMPUTED));
	}

	public void testOperationCheckedBeforeComputation() throws Exception {
		SearchExpression call = search("testMarkRestricted('" + COMPUTED + "')");
		becomeUser(PersonManager.getManager().getRoot());
		assertNull(execute(call));
		becomeUser(_user);
		try {
			execute(call);
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_OPERATION_REQUIRED__FUNCTION_OPERATION,
				ex.getErrorKey().plain());
			return;
		}
		fail("The operation must be checked.");
	}

	public void testUnfiltered() throws Exception {
		TLObject object = newObject(TYPE, "n");
		SearchExpression filtered = search("x -> testMarkFiltered($x) == null");
		SearchExpression passed = search("x -> testMarkPassed($x) == null");
		becomeUser(PersonManager.getManager().getRoot());
		assertEquals(Boolean.FALSE, execute(filtered, object));
		assertEquals(Boolean.FALSE, execute(passed, object));

		becomeUser(_user);
		assertEquals("An object the user must not discover is removed.", Boolean.TRUE, execute(filtered, object));
		assertEquals("The object is passed.", Boolean.FALSE, execute(passed, object));
	}

	public void testResultType() throws Exception {
		TLType argument = TLModelUtil.findType(TYPE);
		TLType other = TlModelFactory.getTLClassType();
		assertEquals("tl.core:Boolean",
			TLModelUtil.qualifiedName(call("testMarkTyped(1)").getType(List.of(argument))));
		assertEquals(other, call("testMarkSecond(1, 2)").getType(Arrays.asList(argument, other)));
	}

	public void testMessageNamesCall() throws Exception {
		assertMessageNames("testMarkFailing(\"text\")", "testMarkFailing('text')");
		assertMessageNames("$x", "x -> testMarkFailingArgument(1, $x)", "text");
	}

	private void assertMessageNames(String source, String script, Object... arguments) throws Exception {
		SearchExpression expr = search(script);
		try {
			execute(expr, arguments);
		} catch (TopLogicException ex) {
			List<String> values = Arrays.stream(ex.getErrorKey().arguments()).map(String::valueOf).toList();
			assertTrue(values.toString(), values.contains(source));
			return;
		}
		fail("Must fail: " + script);
	}

	public void testNamedParameter() throws Exception {
		assertEquals(list("a", 7.0), eval("testMarkNamed('a')"));
		assertEquals(list("a", 1.0), eval("testMarkNamed(else: 1, class: 'a')"));
		assertEquals("Only an omitted argument has the default value.", list("a", null),
			eval("testMarkNamed('a', null)"));
		try {
			search("testMarkNamed(given: 'a')");
		} catch (Exception ex) {
			return;
		}
		fail("The name of the Java parameter is no argument name.");
	}

	public void testFunctionWithAnyNumberOfArguments() throws Exception {
		assertEquals("abc", eval("testMarkThree(a -> b -> c -> $a + $b + $c)"));
		assertEquals("constant", eval("testMarkThree('constant')"));
	}

	private static <T> T inTransaction(Supplier<T> change) {
		try (Transaction tx =
			kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			T result = change.get();
			tx.commit();
			return result;
		}
	}

	private static FunctionCall call(String script) throws Exception {
		return (FunctionCall) search(script);
	}

	private static SearchExpression compile(String script) throws Exception {
		return QueryExecutor.compile(kb(), model(), search(script)).getSearch();
	}

	public static Test suite() {
		return suite(TestFunctionAnnotations.class);
	}

}
