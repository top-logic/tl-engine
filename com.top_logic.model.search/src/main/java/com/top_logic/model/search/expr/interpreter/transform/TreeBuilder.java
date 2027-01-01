/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.interpreter.transform;

import static com.top_logic.basic.treexf.TransformFactory.*;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.treexf.Node;
import com.top_logic.basic.treexf.TreeMaterializer;
import com.top_logic.model.search.expr.Access;
import com.top_logic.model.search.expr.All;
import com.top_logic.model.search.expr.ArithmeticExpr;
import com.top_logic.model.search.expr.AssociationNavigation;
import com.top_logic.model.search.expr.At;
import com.top_logic.model.search.expr.FunctionCall;
import com.top_logic.model.search.expr.InstanceOf;
import com.top_logic.model.search.expr.KBQuery;
import com.top_logic.model.search.expr.Lambda;
import com.top_logic.model.search.expr.Literal;
import com.top_logic.model.search.expr.Referers;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.StringOperation;
import com.top_logic.model.search.expr.Try;
import com.top_logic.model.search.expr.Update;
import com.top_logic.model.search.expr.Var;
import com.top_logic.model.search.expr.html.AttributeMacro;
import com.top_logic.model.search.expr.html.TagMacro;

/**
 * Creates generic {@link Node} trees for transformation out of a concrete {@link SearchExpression}.
 * 
 * @see TreeMaterializer
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public final class TreeBuilder {

	private TreeBuilder() {
		// Static methods only.
	}

	/**
	 * The generic tree of the given expression.
	 * 
	 * @param expr
	 *        The expression, <code>null</code> for a missing optional part.
	 */
	public static Node toTree(SearchExpression expr) {
		return switch (expr) {
			case null -> null;
			case All(var type, var usesSecurity) -> node(expr, value(type), value(usesSecurity));
			// The filters and the unrestricted variant are created by the filter compilation after all
			// structural transformations, they are passed through unchanged.
			case KBQuery query -> node(expr, value(query.instances()), value(query.query()), value(query.conditions()),
				value(query.dynamicFilters()), value(query.filters()), value(query.unrestricted()),
				value(query.usesSecurity()));
			case InstanceOf(var value, var type) -> node(expr, toTree(value), value(type));
			case Access(var self, var part, var usesSecurity) -> node(expr, toTree(self), value(part),
				value(usesSecurity));
			case At(var self, var index, var usesSecurity) -> node(expr, toTree(self), toTree(index),
				value(usesSecurity));
			case Update(var self, var part, var value, var usesSecurity) -> node(expr, toTree(self), value(part),
				toTree(value), value(usesSecurity));
			case Referers(var target, var reference, var usesSecurity) -> node(expr, toTree(target), value(reference),
				value(usesSecurity));
			case AssociationNavigation(var source, var sourceEnd, var destinationEnd, var usesSecurity) -> node(expr,
				toTree(source), value(sourceEnd), value(destinationEnd), value(usesSecurity));
			case Literal(var value) -> node(expr, value(value));
			case ArithmeticExpr(var op, var left, var right) -> node(expr, value(op), toTree(left), toTree(right));
			case Var variable -> node(expr, value(variable.name()));
			case Lambda lambda -> node(expr, value(lambda.name()), toTree(lambda.body()));
			case StringOperation operation -> node(expr, toTree(operation.left()), toTree(operation.right()),
				value(operation.caseSensitive()));
			case FunctionCall call -> expr(FunctionCall.class, node(expr, toTrees(call.arguments())),
				value(call.usesSecurity()));
			case Try(var tryBlock, var catchBlock) -> node(expr, toTree(tryBlock), toTree(catchBlock));
			case TagMacro(var tag, var empty, var attributes) -> {
				List<Node> contents = new ArrayList<>(List.of(value(tag), value(empty)));
				contents.addAll(List.of(toTrees(attributes)));
				yield node(expr, contents.toArray(Node[]::new));
			}
			case AttributeMacro attribute -> node(expr, value(attribute.name()), toTree(attribute.value()));
			default -> node(expr, toTrees(expr.parts()));
		};
	}

	private static Node[] toTrees(List<SearchExpression> parts) {
		return parts.stream().map(TreeBuilder::toTree).toArray(Node[]::new);
	}

	private static Node node(SearchExpression expr, Node... contents) {
		return expr(expr.getId(), contents);
	}

}
