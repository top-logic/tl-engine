/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import static com.top_logic.model.search.expr.SearchExpressionFactory.*;
import static com.top_logic.model.util.TLModelUtil.*;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.model.TLAssociation;
import com.top_logic.model.TLAssociationEnd;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.search.expr.interpreter.DefResolver;
import com.top_logic.util.model.CompatibilityService;

/**
 * Test of the nodes of an expression tree: {@link SearchExpression#mapParts},
 * {@link SearchExpression#parts()} and the binding of variables.
 */
@SuppressWarnings("javadoc")
public class TestSearchExpressionNodes extends TestCase {

	/** A node whose parts do not change is the node itself. */
	public void testMapPartsWithoutChange() {
		SearchExpression condition = var("x");
		for (SearchExpression expr : List.of(
			condition,
			isEqual(condition, literal("a")),
			lambda("x", condition),
			call(condition, literal("a")),
			ifElse(condition, literal("a"), literal("b")))) {
			assertSame(expr, expr.mapParts(part -> part));
		}
	}

	/** An equal part that is another object makes another node, the original does not change. */
	public void testMapPartsWithChange() {
		SearchExpression left = var("x");
		IsEqual expr = isEqual(left, literal("a"));
		SearchExpression replacement = literal("a");

		SearchExpression changed = expr.mapParts(part -> part == left ? part : replacement);

		assertNotSame(expr, changed);
		assertSame(left, changed.parts().get(0));
		assertSame(replacement, changed.parts().get(1));
		assertNotSame(replacement, expr.parts().get(1));
	}

	/** A function keeps its key, so that the variables in its body stay bound. */
	public void testMapPartsKeepsKey() {
		Lambda function = lambda("x", literal("a"));
		Lambda changed = function.mapParts(part -> literal("b"));

		assertNotSame(function, changed);
		assertSame(function.key(), changed.key());
	}

	/** Variables of the same name are bound to the innermost function. */
	public void testBindingByKey() {
		Lambda outer = (Lambda) DefResolver.resolve(lambda("x", isEqual(var("x"), lambda("x", var("x")))));
		IsEqual body = (IsEqual) outer.body();
		Lambda inner = (Lambda) body.right();

		assertSame(outer.key(), ((Var) body.left()).key());
		assertSame(inner.key(), ((Var) inner.body()).key());
		assertNotSame(outer.key(), inner.key());
	}

	/** An association is navigated between two of its own ends only. */
	public void testAssociationNavigation() {
		TLModelImpl model = new TLModelImpl();
		TLModule module = addModule(model, "test");
		TLClass type = addClass(module, "A");
		TLAssociation first = addAssociation(module, "first");
		TLAssociationEnd source = addEnd(first, "source", type);
		TLAssociationEnd destination = addEnd(first, "destination", type);
		TLAssociationEnd other = addEnd(addAssociation(module, "second"), "other", type);

		assertSame(destination, associationNavigation(var("x"), source, destination).destinationEnd());
		try {
			associationNavigation(var("x"), source, other);
			fail("Ends of different associations must be rejected.");
		} catch (IllegalArgumentException ex) {
			// Expected.
		}
	}

	public static Test suite() {
		return TLTestSetup.createTLTestSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestSearchExpressionNodes.class),
			CompatibilityService.Module.INSTANCE, AttributeSettings.Module.INSTANCE));
	}

}
