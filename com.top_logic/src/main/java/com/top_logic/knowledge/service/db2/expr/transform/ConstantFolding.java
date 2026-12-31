/*
 * SPDX-FileCopyrightText: 2009 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2.expr.transform;

import static com.top_logic.knowledge.search.ExpressionFactory.*;

import java.util.List;
import java.util.Set;

import com.top_logic.dob.MetaObject;
import com.top_logic.dob.meta.TypeSystem;
import com.top_logic.knowledge.search.BinaryOperation;
import com.top_logic.knowledge.search.ContextAccess;
import com.top_logic.knowledge.search.CrossProduct;
import com.top_logic.knowledge.search.Eval;
import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.search.Filter;
import com.top_logic.knowledge.search.HasType;
import com.top_logic.knowledge.search.InSet;
import com.top_logic.knowledge.search.InstanceOf;
import com.top_logic.knowledge.search.Intersection;
import com.top_logic.knowledge.search.Literal;
import com.top_logic.knowledge.search.MapTo;
import com.top_logic.knowledge.search.None;
import com.top_logic.knowledge.search.QueryPart;
import com.top_logic.knowledge.search.Reference;
import com.top_logic.knowledge.search.SetExpression;
import com.top_logic.knowledge.search.SetLiteral;
import com.top_logic.knowledge.search.Substraction;
import com.top_logic.knowledge.search.TypeCheck;
import com.top_logic.knowledge.search.UnaryOperation;
import com.top_logic.knowledge.search.Union;
import com.top_logic.knowledge.service.db2.expr.visit.LiteralValue;
import com.top_logic.util.Utils;

/**
 * Transforms an {@link SetExpression} by evaluating operations on constants.
 * 
 * <p>
 * Argument of the visit: Whether there may be no object in whose context the expression is
 * evaluated, see {@link #isPotentiallyNull(Expression, boolean)}.
 * </p>
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class ConstantFolding extends InlineExpressionTransformer<Boolean> {

	private final TypeSystem _typeSystem;

	private ConstantFolding(TypeSystem typeSystem) {
		_typeSystem = typeSystem;
	}

	/**
	 * Evaluates operations on constants in the given {@link SetExpression}.
	 * 
	 * @param typeSystem
	 *        The {@link TypeSystem} the types of the given expression are taken from.
	 * @param search
	 *        The expression to simplify. Its types must have been computed.
	 */
	public static SetExpression foldConstants(TypeSystem typeSystem, SetExpression search) {
		return search.visitSetExpr(new ConstantFolding(typeSystem), Boolean.FALSE);
	}

	@Override
	protected Expression processBinary(BinaryOperation expr, Expression left, Expression right, Boolean arg) {
		switch (expr.getOperator()) {
		case AND: {
			if (LiteralValue.isLiteralTrue(left)) {
				return right;
			}
			if (LiteralValue.isLiteralTrue(right)) {
				return left;
			}
			if (LiteralValue.isLiteralFalse(left)) {
				return left;
			}
			if (LiteralValue.isLiteralFalse(right)) {
				return right;
			}
			break;
		}
		case OR: {
			// Local constant folding.
			if (LiteralValue.isLiteralFalse(left)) {
				return right;
			}
			if (LiteralValue.isLiteralFalse(right)) {
				return left;
			}
			if (LiteralValue.isLiteralTrue(left)) {
				return left;
			}
			if (LiteralValue.isLiteralTrue(right)) {
				return right;
			}
			break;
		}
		case EQTEXT: {
			if (left instanceof Literal leftLiteral && right instanceof Literal rightLiteral) {
				Object leftValue = leftLiteral.getValue();
				return literal(leftValue != null && leftValue.equals(rightLiteral.getValue()));
			}
			break;
		}
		case EQCI:
		case EQBINARY: {
			if (left instanceof Literal) {
				if (right instanceof Literal) {
					if (Utils.equals(((Literal) left).getValue(), ((Literal) right).getValue())) {
						return literal(true);
					}
				}
			}
			break;
		}
		case GE:
		case GT:
		case LE:
		case LT:
			break;
			
		default: 
			throw new IllegalArgumentException("Not a binary operator: " + expr.getOperator());
		}
		return super.processBinary(expr, left, right, arg);
	}
	
	@Override
	protected Expression process(UnaryOperation expr, Expression expression, Boolean arg) {
		switch (expr.getOperator()) {
			case NOT: {
				if (LiteralValue.isLiteralTrue(expression)) {
					return literal(false);
				} else if (LiteralValue.isLiteralFalse(expression)) {
					return literal(true);
				} else {
					break;
				}
			}
			case IS_NULL: {
				if (LiteralValue.isLiteral(expression)) {
					return literal(LiteralValue.isLiteralNull(expression));
				} else {
					break;
				}
			}
			case BRANCH:
			case REVISION:
			case HISTORY_CONTEXT:
			case IDENTIFIER:
			case TYPE_NAME:
				break;

			default:
				throw new IllegalArgumentException("Not an unary operator: " + expr.getOperator());
		}
		return super.process(expr, expression, arg);
	}
	
	@Override
	protected Expression process(Eval expr, Expression context, Expression expression) {
		if (LiteralValue.isLiteral(expression)) {
			// The result does not depend on the context.
			return expression;
		}
		return super.process(expr, context, expression);
	}

	@Override
	protected Expression process(InSet expr, Expression testExpr, SetExpression set) {
		if (set instanceof None) {
			return literal(false);
		}
		if (!_typeSystem.hasCommonInstances(expr.getContext().getPolymorphicType(),
			expr.getSetExpr().getPolymorphicType())) {
			// The set can never contain the value.
			return literal(false);
		}
		if (testExpr instanceof Literal && set instanceof SetLiteral) {
			if (((SetLiteral) set).getValues().contains(((Literal) testExpr).getValue())) {
				return literal(true);
			} else {
				return literal(false);
			}
		}
		return super.process(expr, testExpr, set);
	}
	
	@Override
	protected SetExpression process(Intersection expr, SetExpression left, SetExpression right) {
		if (left instanceof None) {
			return left;
		}
		if (right instanceof None) {
			return right;
		}
		return super.process(expr, left, right);
	}
	
	@Override
	protected SetExpression process(Substraction expr, SetExpression left, SetExpression right) {
		if (left instanceof None) {
			return left;
		}
		if (right instanceof None) {
			return left;
		}
		return super.process(expr, left, right);
	}
	
	@Override
	protected SetExpression process(Union expr, SetExpression left, SetExpression right) {
		if (left instanceof None) {
			return right;
		}
		if (right instanceof None) {
			return left;
		}
		return super.process(expr, left, right);
	}
	
	@Override
	protected SetExpression process(CrossProduct expr, List<SetExpression> expressions) {
		for (SetExpression entryExpr : expressions) {
			if (entryExpr instanceof None) {
				return none();
			}
		}
		return super.process(expr, expressions);
	}
	
	@Override
	protected SetExpression process(Filter expr, SetExpression source, Expression filter) {
		if (source instanceof None) {
			return none();
		}
		if (filter instanceof Literal) {
			boolean value = (Boolean) ((Literal) filter).getValue();
			if (value) {
				return source;
			} else {
				return none();
			}
		}
		return super.process(expr, source, filter);
	}
	
	@Override
	protected SetExpression process(MapTo expr, SetExpression source, Expression mapping) {
		if (source instanceof None) {
			return none();
		}
		return super.process(expr, source, mapping);
	}
	
	@Override
	public SetExpression visitSetLiteral(SetLiteral expr, Boolean arg) {
		if (expr.getValues().isEmpty()) {
			return none();
		}
		return super.visitSetLiteral(expr, arg);
	}
	
	@Override
	protected SetExpression descendSet(QueryPart parent, SetExpression expr, Boolean arg) {
		// Null is not part of a set.
		return super.descendSet(parent, expr, Boolean.FALSE);
	}

	@Override
	public Expression visitEval(Eval expr, Boolean arg) {
		Boolean potentiallyNull = Boolean.valueOf(isPotentiallyNull(expr.getContext(), arg.booleanValue()));
		Expression context = descendExpr(expr, expr.getContext(), arg);
		Expression expression = descendExpr(expr, expr.getExpr(), potentiallyNull);
		return process(expr, context, expression);
	}

	/**
	 * Whether the given expression of item type may deliver no object.
	 * 
	 * @param contextPotentiallyNull
	 *        Whether there may be no object in whose context the expression is evaluated.
	 */
	private static boolean isPotentiallyNull(Expression expr, boolean contextPotentiallyNull) {
		if (expr instanceof ContextAccess) {
			return contextPotentiallyNull;
		} else if (expr instanceof Reference reference) {
			return !reference.getAttribute().isMandatory()
				|| isPotentiallyNull(reference.getContext(), contextPotentiallyNull);
		} else if (expr instanceof Eval eval) {
			return isPotentiallyNull(eval.getExpr(), isPotentiallyNull(eval.getContext(), contextPotentiallyNull));
		} else {
			return false;
		}
	}

	/**
	 * The result of a type check for an object of a statically known type.
	 * 
	 * @param check
	 *        The check to evaluate.
	 * @param typeMatches
	 *        Whether the known type is accepted by the check.
	 * @return <code>null</code>, if the result depends on whether there is an object at all.
	 */
	private static Expression foldTypeCheck(TypeCheck check, boolean typeMatches, Boolean contextPotentiallyNull) {
		if (typeMatches && isPotentiallyNull(check.getContext(), contextPotentiallyNull.booleanValue())) {
			return null;
		}
		return literal(typeMatches);
	}

	@Override
	protected Expression processHasType(HasType expr, Expression context, Boolean arg) {
		Set<? extends MetaObject> potentialContextTypes = expr.getContext().getConcreteTypes();
		if (potentialContextTypes != null && potentialContextTypes.size() < 2) {
			Expression result =
				foldTypeCheck(expr, potentialContextTypes.contains(expr.getDeclaredType()), arg);
			if (result != null) {
				return result;
			}
		}
		return super.processHasType(expr, context, arg);
	}
	
	@Override
	protected Expression processInstanceOf(InstanceOf expr, Expression context, Boolean arg) {
		Set<? extends MetaObject> potentialContextTypes = expr.getContext().getConcreteTypes();
		if (potentialContextTypes != null && potentialContextTypes.size() < 2) {
			boolean typeMatches = !potentialContextTypes.isEmpty()
				&& potentialContextTypes.iterator().next().isSubtypeOf(expr.getDeclaredType());
			Expression result = foldTypeCheck(expr, typeMatches, arg);
			if (result != null) {
				return result;
			}
		}
		return super.processInstanceOf(expr, context, arg);
	}

}
