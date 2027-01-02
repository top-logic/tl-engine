/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.interpreter;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.element.meta.TypeSpec;
import com.top_logic.model.ModelKind;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLType;
import com.top_logic.model.impl.TLUnionType;
import com.top_logic.model.search.expr.Access;
import com.top_logic.model.search.expr.All;
import com.top_logic.model.search.expr.AnnotatedSearchExpression;
import com.top_logic.model.search.expr.ArithmeticExpr;
import com.top_logic.model.search.expr.AssociationNavigation;
import com.top_logic.model.search.expr.At;
import com.top_logic.model.search.expr.BooleanExpression;
import com.top_logic.model.search.expr.Call;
import com.top_logic.model.search.expr.Compare;
import com.top_logic.model.search.expr.Desc;
import com.top_logic.model.search.expr.Filter;
import com.top_logic.model.search.expr.Flatten;
import com.top_logic.model.search.expr.Foreach;
import com.top_logic.model.search.expr.FunctionCall;
import com.top_logic.model.search.expr.FunctionValue;
import com.top_logic.model.search.expr.GetDay;
import com.top_logic.model.search.expr.IfElse;
import com.top_logic.model.search.expr.Intersection;
import com.top_logic.model.search.expr.KBQuery;
import com.top_logic.model.search.expr.Lambda;
import com.top_logic.model.search.expr.Length;
import com.top_logic.model.search.expr.ListExpr;
import com.top_logic.model.search.expr.Literal;
import com.top_logic.model.search.expr.Recursion;
import com.top_logic.model.search.expr.Referers;
import com.top_logic.model.search.expr.Round;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SingleElement;
import com.top_logic.model.search.expr.Singleton;
import com.top_logic.model.search.expr.Size;
import com.top_logic.model.search.expr.Sort;
import com.top_logic.model.search.expr.Try;
import com.top_logic.model.search.expr.Union;
import com.top_logic.model.search.expr.Var;
import com.top_logic.model.util.TLModelUtil;

/**
 * Computation of {@link SearchExpression} types.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class TypeResolver {

	private static final String FLOAT_TYPE = "tl.core:Float";

	private final TLModel _model;

	private final Map<SearchExpression, TLType> _types = new IdentityHashMap<>();

	private TLType _any;

	/**
	 * Creates a {@link TypeResolver}.
	 */
	public TypeResolver(TLModel model) {
		_model = model;
	}

	/**
	 * Determines the types of the given expression and all of its parts.
	 * 
	 * @return The {@link #getType(SearchExpression) type} of the given expression.
	 */
	public TLType resolve(SearchExpression expr) {
		// A function gives a missing optional argument the type null.
		List<SearchExpression> parts = expr instanceof FunctionCall call ? call.arguments() : expr.parts();
		List<TLType> partTypes = new ArrayList<>(parts.size());
		for (SearchExpression part : parts) {
			partTypes.add(part == null ? null : resolve(part));
		}
		TLType type = compute(expr, partTypes);
		_types.put(expr, type);
		return type;
	}

	/**
	 * The {@link TLType} of the evaluation result of the given part of a {@link #resolve(SearchExpression)
	 * resolved} expression, <code>null</code>, if it is not known.
	 */
	public TLType getType(SearchExpression part) {
		return _types.get(part);
	}

	/**
	 * @param parts
	 *        The types of the {@link SearchExpression#parts() parts}.
	 */
	private TLType compute(SearchExpression expr, List<TLType> parts) {
		return switch (expr) {
			case BooleanExpression node when !(node instanceof Compare) -> orAny(type(TypeSpec.BOOLEAN_TYPE));
			case Compare node -> orAny(type(TypeSpec.INTEGER_TYPE));
			case Length node -> orAny(type(TypeSpec.INTEGER_TYPE));
			case Size node -> orAny(type(TypeSpec.INTEGER_TYPE));
			case Round node -> orAny(type(FLOAT_TYPE));
			case GetDay node -> orAny(type(TypeSpec.DATE_TYPE));
			case Literal(var value) -> switch (value) {
				case Boolean bool -> orAny(type(TypeSpec.BOOLEAN_TYPE));
				case String text -> orAny(type(TypeSpec.STRING_TYPE));
				case Number number -> orAny(type(FLOAT_TYPE));
				case null, default -> null;
			};

			case Access node -> isDeleted(node.part()) ? null : orAny(node.part().getType());
			case AssociationNavigation node -> isDeleted(node.destinationEnd()) ? null
				: orAny(node.destinationEnd().getType());
			case Referers node -> isDeleted(node.reference()) ? null : orAny(node.reference().getOwner());
			case All node -> isDeleted(node.instanceType()) ? null : orAny(node.instanceType());
			case KBQuery node -> orAny(node.getClassType());
			case FunctionCall node -> orAny(node.getType(parts));

			// The value of a variable is not followed, see ResultTypes.
			case Var node -> any();
			case Union node -> union(parts.get(0), parts.get(1));

			case IfElse node -> orAny(parts.get(1));
			case Foreach node -> orAny(parts.get(1));

			// The type of the function, the left operand, or the (first) processed value.
			case Lambda node -> orAny(parts.get(0));
			case FunctionValue node -> orAny(parts.get(0));
			case AnnotatedSearchExpression node -> parts.get(0);
			case Call node -> orAny(parts.get(0));
			case ArithmeticExpr node -> orAny(parts.get(0));
			case At node -> orAny(parts.get(0));
			case Recursion node -> orAny(parts.get(0));
			case Intersection node -> orAny(parts.get(0));
			case Filter node -> orAny(parts.get(0));
			case Flatten node -> orAny(parts.get(0));
			case Singleton node -> orAny(parts.get(0));
			case SingleElement node -> orAny(parts.get(0));
			case Desc node -> orAny(parts.get(0));
			case Sort node -> orAny(parts.get(0));
			case Try node -> orAny(parts.get(0));
			case ListExpr node -> parts.isEmpty() ? null : orAny(parts.get(0));

			default -> null;
		};
	}

	private TLType union(TLType left, TLType right) {
		if (left == null || right == null) {
			return null;
		}
		if (left.getModelKind() == ModelKind.CLASS && right.getModelKind() == ModelKind.CLASS) {
			return new TLUnionType(_model, (TLClass) left, (TLClass) right);
		}
		return null;
	}

	private TLType orAny(TLType type) {
		return type == null ? any() : type;
	}

	private TLType any() {
		if (_any == null) {
			TLModule utilModule = _model.getModule("tl.util");
			if (utilModule != null) {
				_any = utilModule.getType("Any");
			}
		}
		return _any;
	}

	private TLType type(String name) {
		return TLModelUtil.findType(_model, name);
	}

	/**
	 * Whether the model element was deleted since the expression using it was created.
	 */
	private static boolean isDeleted(TLModelPart part) {
		return !part.tValid();
	}

}
