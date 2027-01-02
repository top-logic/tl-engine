/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2.expr.transform;

import static com.top_logic.knowledge.search.ExpressionFactory.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BinaryOperator;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import junit.framework.Test;

import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.knowledge.service.db2.AbstractDBKnowledgeBaseTest;

import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.search.ExpressionFactory;
import com.top_logic.knowledge.search.SetExpression;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.db2.expr.visit.SimpleExpressionEvaluator;
import com.top_logic.knowledge.service.db2.expr.visit.TypeBinding;

/**
 * Tests searching with conditions that combine many alternatives.
 *
 * <p>
 * The expected result is computed in memory with the {@link SimpleExpressionEvaluator}.
 * </p>
 *
 * @see ExpressionNormalization
 */
public class TestLargeConditions extends AbstractDBKnowledgeBaseTest {

	/** Number of objects with numbers. */
	private static final int OBJECTS = 42;

	/** Number of different texts of the objects. */
	private static final int TEXTS = 7;

	private static final String REFERENCE = REFERENCE_MONO_CUR_GLOBAL_NAME;

	/** All numbers of groups to test. The results of the first ones differ. */
	private static final int[] GROUPS = { 1, 2, 5, 8, 15, 40 };

	private final List<KnowledgeObject> _ds = new ArrayList<>();

	private final List<KnowledgeObject> _es = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		Transaction tx = begin();
		for (int n = 0; n < TEXTS; n++) {
			KnowledgeObject d = newD("d" + n);
			d.setAttributeValue(A2_NAME, text(n));
			_ds.add(d);
		}
		for (int n = 0; n < OBJECTS; n++) {
			KnowledgeObject e = newE("e" + n);
			e.setAttributeValue(A2_NAME, text(n / TEXTS));
			e.setAttributeValue(E1_NAME, Integer.valueOf(n));
			e.setAttributeValue(E2_NAME, Integer.valueOf(n * 11 % OBJECTS));
			e.setAttributeValue(REFERENCE, _ds.get(n % TEXTS));
			_es.add(e);
		}
		commit(tx);
	}

	@Override
	protected void tearDown() throws Exception {
		_ds.clear();
		_es.clear();
		super.tearDown();
	}

	/** <code>(a1 and b1) or (a2 and b2) or ...</code> */
	public void testAlternativesOfConjunctions() {
		for (int count : GROUPS) {
			assertSearch(combine(count, ExpressionFactory::or, n -> and(first(n), second(n))));
		}
	}

	/** <code>(a1 or b1) and (a2 or b2) and ...</code> */
	public void testConjunctionOfAlternatives() {
		for (int count : GROUPS) {
			assertSearch(combine(count, ExpressionFactory::and, n -> or(outer(n), second(n))));
		}
	}

	/** The negation of a conjunction is an alternative and vice versa. */
	public void testNegation() {
		for (int count : GROUPS) {
			assertSearch(not(combine(count, ExpressionFactory::or, n -> and(first(n), second(n)))));
			assertSearch(not(combine(count, ExpressionFactory::and, n -> or(outer(n), not(second(n))))));
		}
	}

	/** Conditions on a referenced object, and on its containment in a set. */
	public void testReferences() {
		for (int count : new int[] { 1, 2, 5, 8 }) {
			assertSearch(combine(count, ExpressionFactory::and,
				n -> or(outer(n), or(referencedText(n), not(referenceIn(n))))),
				e -> groups(count).allMatch(n -> isOuter(e, n) || isText(e, n) || !isReferenceIn(e, n)));
			assertSearch(combine(count, ExpressionFactory::or,
				n -> and(first(n), and(referenceIn(n), second(n)))),
				e -> groups(count).anyMatch(n -> isFirst(e, n) && isReferenceIn(e, n) && isSecond(e, n)));
			assertSearch(combine(count, ExpressionFactory::and,
				n -> or(outer(n), referenceIn(n))),
				e -> groups(count).allMatch(n -> isOuter(e, n) || isReferenceIn(e, n)));
		}
	}

	/** Conditions on the type of the searched objects, whose types are stored in different tables. */
	public void testTypes() {
		List<KnowledgeObject> all = new ArrayList<>(_ds);
		all.addAll(_es);
		for (int count : GROUPS) {
			assertSearch(anyOf(D_NAME), all, combine(count, ExpressionFactory::and,
				n -> or(hasType(n % 2 == 0 ? D_NAME : E_NAME), not(textIs(n)))));
			assertSearch(anyOf(D_NAME), all, combine(count, ExpressionFactory::or,
				n -> and(or(hasType(E_NAME), textIs(n + 1)), textIs(n))));
		}
	}

	private void assertSearch(Expression condition) {
		assertSearch(allOf(E_NAME), _es, condition);
	}

	private void assertSearch(SetExpression base, List<KnowledgeObject> objects, Expression condition) {
		SetExpression search = filter(base, condition);
		TypeBinding.bindTypes(KBUtils.typeSystem(kb()), new ExpressionCompileProtocol(new AssertProtocol()), search);
		assertResult(search, objects.stream()
			.filter(object -> SimpleExpressionEvaluator.matches(condition, object))
			.collect(Collectors.toSet()));
	}

	/**
	 * @param expected
	 *        Whether the object with the given index is expected in the result. The evaluation in memory
	 *        does not resolve references.
	 */
	private void assertSearch(Expression condition, IntPredicate expected) {
		assertResult(filter(allOf(E_NAME), condition),
			IntStream.range(0, OBJECTS).filter(expected).mapToObj(_es::get).collect(Collectors.toSet()));
	}

	private void assertResult(SetExpression search, Set<KnowledgeObject> expected) {
		List<KnowledgeObject> result = kb().search(queryUnresolved(ExpressionCopy.copy(search)));
		assertEquals(expected, toSet(result));
		assertEquals("Each object is found once.", expected.size(), result.size());
	}

	private static IntStream groups(int count) {
		return IntStream.range(0, count);
	}

	private static Expression combine(int count, BinaryOperator<Expression> operator, IntFunction<Expression> groups) {
		return IntStream.range(0, count).mapToObj(groups).reduce(operator).get();
	}

	/** A condition that is fulfilled by few objects. */
	private static Expression first(int n) {
		return gt(attribute(E_NAME, E1_NAME), literal(Integer.valueOf(OBJECTS - 5 - n % 20)));
	}

	private static boolean isFirst(int e, int n) {
		return e > OBJECTS - 5 - n % 20;
	}

	/** A condition that is fulfilled by most objects. */
	private static Expression outer(int n) {
		return lt(attribute(E_NAME, E1_NAME), literal(Integer.valueOf(OBJECTS - 2 - n % 20)));
	}

	private static boolean isOuter(int e, int n) {
		return e < OBJECTS - 2 - n % 20;
	}

	private static Expression second(int n) {
		return lt(attribute(E_NAME, E2_NAME), literal(Integer.valueOf(3 + n * 5 % 23)));
	}

	private static boolean isSecond(int e, int n) {
		return e * 11 % OBJECTS < 3 + n * 5 % 23;
	}

	private static Expression textIs(int n) {
		return eqBinary(attribute(A_NAME, A2_NAME), literal(text(n)));
	}

	private static Expression referencedText(int n) {
		return eqBinary(attribute(reference(E_NAME, REFERENCE), A_NAME, A2_NAME), literal(text(n)));
	}

	private static boolean isText(int e, int n) {
		return e % TEXTS == n % TEXTS;
	}

	private static Expression referenceIn(int n) {
		return inSet(reference(E_NAME, REFERENCE), ds(n));
	}

	private static boolean isReferenceIn(int e, int n) {
		return isText(e, n) || isText(e, n + 2);
	}

	private static SetExpression ds(int n) {
		return filter(allOf(D_NAME), or(textIs(n), textIs(n + 2)));
	}

	private static String text(int n) {
		return "t" + n % TEXTS;
	}

	/** Suite of the tests. */
	public static Test suite() {
		return suite(TestLargeConditions.class);
	}

}
