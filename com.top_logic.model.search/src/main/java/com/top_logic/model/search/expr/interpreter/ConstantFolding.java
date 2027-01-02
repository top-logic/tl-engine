/*
 * SPDX-FileCopyrightText: 2013 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.interpreter;

import static com.top_logic.model.search.expr.SearchExpressionFactory.*;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.NamedConstant;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.And;
import com.top_logic.model.search.expr.ArithmeticExpr;
import com.top_logic.model.search.expr.Call;
import com.top_logic.model.search.expr.Compare;
import com.top_logic.model.search.expr.CompareOp;
import com.top_logic.model.search.expr.DynamicGet;
import com.top_logic.model.search.expr.DynamicInstanceOf;
import com.top_logic.model.search.expr.Filter;
import com.top_logic.model.search.expr.FunctionCall;
import com.top_logic.model.search.expr.GetDay;
import com.top_logic.model.search.expr.IfElse;
import com.top_logic.model.search.expr.IsEmpty;
import com.top_logic.model.search.expr.IsEqual;
import com.top_logic.model.search.expr.Lambda;
import com.top_logic.model.search.expr.Length;
import com.top_logic.model.search.expr.ListExpr;
import com.top_logic.model.search.expr.Literal;
import com.top_logic.model.search.expr.Not;
import com.top_logic.model.search.expr.Or;
import com.top_logic.model.search.expr.Round;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SingleElement;
import com.top_logic.model.search.expr.Singleton;
import com.top_logic.model.search.expr.Size;
import com.top_logic.model.search.expr.Union;
import com.top_logic.model.search.expr.Var;
import com.top_logic.model.search.expr.compile.transform.HasSideEffects;
import com.top_logic.model.search.expr.config.SearchBuilder;
import com.top_logic.model.search.expr.config.operations.ScriptFunction;

/**
 * Inline transformation that directly computes operations on constant values.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class ConstantFolding {

	/**
	 * Transforms the given expression.
	 * 
	 * @param expr
	 *        The expression to transform.
	 * @return The transformed expression.
	 */
	public static SearchExpression transform(SearchExpression expr) {
		return new Fold().fold(expr);
	}

	private static class Fold {

		private final Map<NamedConstant, Object> _bindings = new HashMap<>();

		/**
		 * The arguments of the enclosing {@link Call}s that wait for the function they are applied
		 * to, the argument of the innermost {@link Call} last.
		 *
		 * <p>
		 * The pending arguments are only visible in the {@link Call#function() function position}
		 * of a {@link Call} and in the {@link Lambda#body() body} of a {@link Lambda}, which sees
		 * the arguments left after the {@link Lambda} took its own one, see
		 * {@link #fold(SearchExpression)}. All other parts of an expression are folded with an empty
		 * stack, since a function found there is not the one being called, see
		 * {@link #foldPart(SearchExpression)}.
		 * </p>
		 *
		 * <p>
		 * A {@link Lambda} replaces the argument it takes with <code>null</code>, if the
		 * {@link Call} providing the argument is to be dropped.
		 * </p>
		 */
		private List<SearchExpression> _stack = new ArrayList<>();

		/**
		 * Folds an expression whose value is applied to the pending arguments.
		 */
		SearchExpression fold(SearchExpression expr) {
			return switch (expr) {
				case Call call -> foldCall(call);
				case Lambda lambda -> foldLambda(lambda);
				case Var variable -> _bindings.containsKey(variable.key()) ? literal(_bindings.get(variable.key()))
					: variable;
				default -> foldOperation(expr.mapParts(this::foldPart));
			};
		}

		/**
		 * Folds a part that is not applied to the pending arguments.
		 */
		private SearchExpression foldPart(SearchExpression part) {
			List<SearchExpression> pending = _stack;
			_stack = new ArrayList<>();
			try {
				return fold(part);
			} finally {
				_stack = pending;
			}
		}

		private SearchExpression foldCall(Call expr) {
			SearchExpression argument = foldPart(expr.argument());
			push(argument);
			SearchExpression function = fold(expr.function());
			SearchExpression top = pop();

			if (top == null) {
				return function;
			}
			// Keep function call.
			return function == expr.function() && top == expr.argument() ? expr : new Call(function, top);
		}

		private SearchExpression foldLambda(Lambda expr) {
			if (_stack.isEmpty()) {
				// The result is a function value.
				return expr.withBody(fold(expr.body()));
			}

			SearchExpression top = pop();
			if (isLiteral(top)) {
				_bindings.put(expr.key(), literalValue(top));
				SearchExpression result = fold(expr.body());
				_bindings.remove(expr.key());

				// Remove call.
				push(null);
				return result;
			} else {
				// Keep call.
				Lambda result = expr.withBody(fold(expr.body()));
				push(top);
				return result;
			}
		}

		private SearchExpression pop() {
			return _stack.remove(_stack.size() - 1);
		}

		private void push(SearchExpression top) {
			_stack.add(top);
		}

		/**
		 * Computes an operation, whose operands are already folded.
		 */
		private static SearchExpression foldOperation(SearchExpression expr) {
			return switch (expr) {
				case CompareOp node -> foldCompareOp(node);
				case Compare node -> foldCompare(node);
				case Round node -> foldRound(node);
				case GetDay node -> foldGetDay(node);
				case ArithmeticExpr node -> foldArithmeticExpr(node);
				case And node -> foldAnd(node);
				case Or node -> foldOr(node);
				case Filter node -> foldFilter(node);
				case Union node -> foldUnion(node);
				case Length node -> foldLength(node);
				case Size node -> foldSize(node);
				case ListExpr node -> foldListExpr(node);
				case IfElse node -> foldIfElse(node);
				case IsEqual node -> foldIsEqual(node);
				case SingleElement node -> foldSingleElement(node);
				case Singleton node -> foldSingleton(node);
				case IsEmpty node -> foldIsEmpty(node);
				case FunctionCall node -> foldFunctionCall(node);
				case Not(Literal(var value)) -> literal(Boolean.valueOf(!SearchExpression.isTrue(value)));
				default -> expr;
			};
		}

		private static SearchExpression foldCompareOp(CompareOp expr) {
			SearchExpression leftResult = expr.left();
			SearchExpression rightResult = expr.right();
			if (isDecided(leftResult) && isDecided(rightResult)) {
				return literal(expr.compute(literalValue(leftResult), literalValue(rightResult)));
			}
			return expr;
		}

		private static SearchExpression foldCompare(Compare expr) {
			SearchExpression leftResult = expr.left();
			SearchExpression rightResult = expr.right();
			// The language of the user executing the script is not known yet.
			if (isLiteral(leftResult) && isLiteral(rightResult)
				&& !Compare.isLanguageDependent(literalValue(leftResult))
				&& !Compare.isLanguageDependent(literalValue(rightResult))) {
				return literal(expr.compute(literalValue(leftResult), literalValue(rightResult)));
			}
			return expr;
		}

		private static SearchExpression foldRound(Round expr) {
			SearchExpression leftResult = expr.left();
			SearchExpression rightResult = expr.right();
			if (isLiteral(leftResult) && isLiteral(rightResult)) {
				return literal(expr.compute(literalValue(leftResult), literalValue(rightResult)));
			}
			return expr;
		}

		private static SearchExpression foldGetDay(GetDay expr) {
			SearchExpression argumentResult = expr.argument();
			if (isLiteral(argumentResult)) {
				return literal(expr.compute(literalValue(argumentResult)));
			}
			return expr;
		}

		private static SearchExpression foldArithmeticExpr(ArithmeticExpr expr) {
			SearchExpression leftResult = expr.left();
			SearchExpression rightResult = expr.right();
			if (isLiteral(leftResult) && isLiteral(rightResult)) {
				return literal(expr.compute(literalValue(leftResult), literalValue(rightResult)));
			}
			return expr;
		}

		private static SearchExpression foldAnd(And expr) {
			SearchExpression leftResult = expr.left();
			SearchExpression rightResult = expr.right();
			if (isLiteral(leftResult)) {
				boolean literalLeft = literalBoolean(leftResult);
				if (literalLeft) {
					return toBoolean(rightResult);
				} else {
					// Convert a literal of any other type to a boolean literal.
					return literal(Boolean.valueOf(literalLeft));
				}
			}

			if (isLiteral(rightResult)) {
				boolean literalRight = literalBoolean(rightResult);
				if (literalRight) {
					return toBoolean(leftResult);
				} else if (HasSideEffects.test(leftResult)) {
					return expr;
				} else {
					return literal(Boolean.valueOf(literalRight));
				}
			}

			return expr;
		}

		private static SearchExpression foldOr(Or expr) {
			SearchExpression leftResult = expr.left();
			SearchExpression rightResult = expr.right();
			if (isLiteral(leftResult)) {
				boolean literalLeft = literalBoolean(leftResult);
				if (!literalLeft) {
					return rightResult;
				} else {
					return leftResult;
				}
			}

			// Note: Must not take rightResult, if it is a literal and considered to be true. This
			// would break expressions like $x || $y || "unknown" where one expects the first
			// non-empty value to be retrieved.

			return expr;
		}

		private static SearchExpression foldFilter(Filter expr) {
			SearchExpression baseResult = expr.base();
			SearchExpression functionResult = expr.function();
			if (isLiteral(functionResult)) {
				if (literalBoolean(functionResult)) {
					// The result is a list, also if the base is none.
					return isLiteral(baseResult)
						? literal(Collections.unmodifiableList(new ArrayList<>(literalCollection(baseResult))))
						: CollectionValues.isList(baseResult) ? baseResult : expr;
				} else if (!HasSideEffects.test(baseResult)) {
					// Drop base.
					return literal(Collections.emptyList());
				}
			} else if (isLiteral(baseResult)) {
				if (isEmptyCollection(baseResult) && !HasSideEffects.test(functionResult)) {
					// Drop filter.
					return literal(Collections.emptyList());
				}
			} else if (baseResult instanceof Union(var left, var right)) {
				// The kind of collection and its duplicates do not matter here, so that an access to the
				// instances of a type is filtered directly.
				if (CollectionValues.isEmptyCollection(left) && CollectionValues.isDistinct(right)) {
					return filter(right, functionResult);
				}
				if (CollectionValues.isEmptyCollection(right) && CollectionValues.isDistinct(left)) {
					return filter(left, functionResult);
				}
			}

			return expr;
		}

		private static SearchExpression foldUnion(Union expr) {
			SearchExpression leftResult = expr.left();
			SearchExpression rightResult = expr.right();
			if (isLiteral(leftResult) && isLiteral(rightResult)) {
				// The elements stay in the order of the operands.
				Set<Object> union = new LinkedHashSet<>(literalCollection(leftResult));
				union.addAll(literalCollection(rightResult));
				return literal(union);
			}
			// The union is a set, also if the only operand with elements is none.
			if (isLiteral(leftResult) && isEmptyCollection(leftResult) && CollectionValues.isSet(rightResult)) {
				return rightResult;
			}
			if (isLiteral(rightResult) && isEmptyCollection(rightResult) && CollectionValues.isSet(leftResult)) {
				return leftResult;
			}

			return expr;
		}

		private static SearchExpression foldLength(Length expr) {
			SearchExpression stringResult = expr.argument();
			if (isLiteral(stringResult)) {
				return literal(expr.compute(literalValue(stringResult)));
			}
			return expr;
		}

		private static SearchExpression foldSize(Size expr) {
			SearchExpression listResult = expr.argument();
			if (isLiteral(listResult)) {
				return literal(expr.compute(literalValue(listResult)));
			}
			if (listResult instanceof ListExpr && !HasSideEffects.test(listResult)) {
				return literal(SearchExpression.toNumber(((ListExpr) listResult).elements().size()));
			}
			return expr;
		}

		private static SearchExpression foldListExpr(ListExpr expr) {
			List<SearchExpression> elementsResult = expr.elements();
			if (elementsResult.isEmpty()) {
				return literal(Collections.emptyList());
			}

			boolean allLiterals = true;
			for (SearchExpression element : elementsResult) {
				if (!isLiteral(element)) {
					allLiterals = false;
					break;
				}
			}
			if (allLiterals) {
				ArrayList<Object> value = new ArrayList<>(elementsResult.size());
				for (SearchExpression element : elementsResult) {
					value.add(literalValue(element));
				}
				return literal(Collections.unmodifiableList(value));
			}
			return expr;
		}

		private static SearchExpression foldIfElse(IfElse expr) {
			SearchExpression conditionResult = expr.condition();
			SearchExpression ifResult = expr.ifClause();
			SearchExpression elseResult = expr.elseClause();
			if (isLiteral(conditionResult)) {
				boolean decision = literalBoolean(conditionResult);
				if (decision) {
					return ifResult;
				} else {
					return elseResult;
				}
			}
			return expr;
		}

		private static SearchExpression foldIsEqual(IsEqual expr) {
			SearchExpression leftResult = expr.left();
			SearchExpression rightResult = expr.right();
			if (isDecided(leftResult) && isDecided(rightResult)) {
				return literal(expr.compute(literalValue(leftResult), literalValue(rightResult)));
			}
			return expr;
		}

		private static SearchExpression foldSingleElement(SingleElement expr) {
			SearchExpression argumentResult = expr.argument();
			if (isLiteral(argumentResult)) {
				return literal(expr.compute(literalValue(argumentResult)));
			}
			return expr;
		}

		private static SearchExpression foldSingleton(Singleton expr) {
			SearchExpression argumentResult = expr.argument();
			if (isLiteral(argumentResult)) {
				return literal(Singleton.compute(literalValue(argumentResult)));
			}
			return expr;
		}

		private static SearchExpression foldIsEmpty(IsEmpty expr) {
			SearchExpression argumentResult = expr.argument();
			if (isLiteral(argumentResult)) {
				return literal(expr.compute(literalValue(argumentResult)));
			}
			return expr;
		}

		private static SearchExpression foldFunctionCall(FunctionCall expr) {
			List<SearchExpression> argumentsResult = expr.arguments();
			if (!expr.isSideEffectFree()) {
				return expr;
			}

			// Make model access static, if possible.
			if (expr.function() == DynamicGet.INSTANCE) {
				SearchExpression property = argumentsResult.get(1);
				if (isLiteral(property)) {
					return access(argumentsResult.get(0), (TLStructuredTypePart) literalValue(property),
						expr.usesSecurity());
				} else {
					return expr;
				}
			} else if (expr.function() == DynamicInstanceOf.INSTANCE) {
				SearchExpression type = argumentsResult.get(1);
				if (isLiteral(type)) {
					return instanceOf(argumentsResult.get(0), (TLStructuredType) literalValue(type));
				} else {
					return expr;
				}
			}

			for (SearchExpression argExpr : argumentsResult) {
				if (!isLiteral(argExpr)) {
					return expr;
				}
			}

			int size = argumentsResult.size();
			Object[] arguments = new Object[size];
			for (int n = 0; n < size; n++) {
				arguments[n] = literalValue(argumentsResult.get(n));
			}

			if (expr.canEvaluateAtCompileTime(arguments)) {
				return literal(expr.evalAtCompileTime(arguments));
			} else {
				return expr;
			}
		}

		/**
		 * Whether the given operand of a condition is a constant that is compared the same way for
		 * every user.
		 * 
		 * <p>
		 * An object is compared by its label, but the language of the user executing the script is
		 * not known yet.
		 * </p>
		 */
		private static boolean isDecided(SearchExpression operand) {
			return isLiteral(operand) && !CompareOp.isLanguageDependent(literalValue(operand));
		}

		private static SearchExpression toBoolean(SearchExpression result) {
			if (isLiteral(result)) {
				// Make sure, no non-boolean type is ever returned from an and combinator.
				return literal(Boolean.valueOf(literalBoolean(result)));
			} else {
				try {
					ScriptFunction toBoolean = SearchBuilder.getInstance().getFunction("toBoolean");
					if (toBoolean == null) {
						throw new IllegalStateException("Missing built-in method 'toBoolean'.");
					}
					return toBoolean.build(null, new SearchExpression[] { result });
				} catch (ConfigurationException ex) {
					throw new ConfigurationError(ex);
				}
			}
		}
	}

	/**
	 * Whether the given {@link SearchExpression} represents a literal value.
	 */
	public static boolean isLiteral(SearchExpression result) {
		return result instanceof Literal;
	}

	/**
	 * The literal value represented by the given {@link SearchExpression} converted to boolean.
	 */
	public static boolean literalBoolean(SearchExpression leftResult) {
		return SearchExpression.isTrue(literalValue(leftResult));
	}

	/**
	 * Whether the literal value represented by the given {@link SearchExpression} can be
	 * interpreted as empty collection.
	 */
	public static boolean isEmptyCollection(SearchExpression baseResult) {
		return literalCollection(baseResult).isEmpty();
	}

	/**
	 * The literal value represented by the given {@link SearchExpression} as collection.
	 */
	public static Collection<?> literalCollection(SearchExpression leftResult) {
		return SearchExpression.asCollection(literalValue(leftResult));
	}

	/**
	 * The literal value represented by the given {@link SearchExpression}.
	 */
	public static Object literalValue(SearchExpression leftResult) {
		return ((Literal) leftResult).value();
	}
}
