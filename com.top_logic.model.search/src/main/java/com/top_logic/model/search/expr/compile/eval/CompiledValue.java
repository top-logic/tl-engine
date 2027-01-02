/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.model.search.expr.compile.eval;

import com.top_logic.dob.MetaObject;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.search.ExpressionFactory;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.IsEqual;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.security.ReferenceContext;

/**
 * Value which can create an {@link Expression} to execute in the database.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public abstract class CompiledValue extends Value {

	/**
	 * Indicates that creating an {@link Expression} is not possible because of incompatible types.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public static class IncompatibleTypes extends Exception {
		// marker class
	}

	@Override
	public CompiledValue compiled() {
		return this;
	}

	@Override
	public SearchExpression interpreted() {
		return null;
	}

	/**
	 * The database type of the {@link #compiled() compilation result}.
	 */
	public abstract MetaObject compiledType();

	/**
	 * Checks that the {@link #compiledType()} is compatible with the given {@link MetaObject} if
	 * possible.
	 * 
	 * <p>
	 * The value may adapt its own {@link #compiledType()} with respect to the argument type.
	 * </p>
	 * 
	 * @param type
	 *        The expected super type of {@link #compiledType()} for this {@link Value}.
	 * @return <code>true</code> if {@link #compiledType()} is compatible with the given type.
	 */
	public abstract boolean notifyExpectedCompiledType(MetaObject type);

	/**
	 * Whether this {@link CompiledValue} needs an {@link EvalContext evaluation context} to create
	 * the {@link Expression}
	 * 
	 * @see #buildExpression(EvalContext)
	 * 
	 * @return Whether the method {@link #buildExpression(EvalContext)} can not be called without
	 *         context.
	 */
	public abstract boolean needsEvalContext();

	/**
	 * Creates the {@link Expression} to use in the database as
	 * {@link ExpressionFactory#filter(com.top_logic.knowledge.search.SetExpression, Expression)
	 * filter}.
	 * 
	 * @param context
	 *        {@link EvalContext} to get necessary informations to create the result
	 *        {@link Expression}. The context must not be accessed when {@link #needsEvalContext()}
	 *        is <code>false</code>.
	 * @throws CompiledValue.IncompatibleTypes
	 *         iif the {@link Expression} could not be created due to incompatible types. In this
	 *         case {@link #eval(TLObject, EvalContext)} will be called.
	 */
	public abstract Expression buildExpression(EvalContext context) throws CompiledValue.IncompatibleTypes;

	/**
	 * Creates a condition for the database that is fulfilled by each object, for which
	 * {@link #eval(TLObject, EvalContext)} yields <code>true</code>, but possibly also by others.
	 * 
	 * <p>
	 * It reduces the number of objects on which this value must be evaluated in memory, if
	 * {@link #buildExpression(EvalContext)} fails.
	 * </p>
	 * 
	 * @param context
	 *        See {@link #buildExpression(EvalContext)}.
	 * @return <code>null</code>, if the database cannot exclude any object.
	 */
	public Expression buildPreselection(EvalContext context) {
		try {
			return buildExpression(context);
		} catch (CompiledValue.IncompatibleTypes ex) {
			return null;
		}
	}

	/**
	 * Creates an {@link Expression} that is true exactly when {@link #eval(TLObject, EvalContext)}
	 * yields a value that is {@link SearchExpression#isTrue(Object) true} in TL-Script, and false
	 * otherwise.
	 *
	 * <p>
	 * In contrast to {@link #buildExpression(EvalContext)}, the result is never SQL
	 * <code>UNKNOWN</code>. As top-level filter, an <code>UNKNOWN</code> condition drops the row
	 * just like <code>false</code>, and <code>and</code> and <code>or</code> preserve this
	 * equivalence. A negation does not: TL-Script negates a <code>null</code> value to
	 * <code>true</code>, whereas SQL negates <code>UNKNOWN</code> to <code>UNKNOWN</code>.
	 * Therefore, a negation must be built from this condition.
	 * </p>
	 *
	 * <p>
	 * The default implementation supports boolean values only and guards the value with
	 * {@link #buildIsNull(EvalContext)}.
	 * </p>
	 *
	 * @param context
	 *        See {@link #buildExpression(EvalContext)}.
	 * @throws CompiledValue.IncompatibleTypes
	 *         See {@link #buildExpression(EvalContext)}.
	 */
	public Expression buildCondition(EvalContext context) throws CompiledValue.IncompatibleTypes {
		if (compiledType() != MOPrimitive.BOOLEAN) {
			throw new CompiledValue.IncompatibleTypes();
		}
		Expression isNull = buildIsNull(context);
		if (ExpressionFactory.isLiteralTrue(isNull)) {
			return ExpressionFactory.literal(Boolean.FALSE);
		}
		return ExpressionFactory.and(notNull(isNull), buildExpression(context));
	}

	/**
	 * Creates an {@link Expression} that is true exactly when {@link #eval(TLObject, EvalContext)}
	 * yields <code>null</code>, and false otherwise (never SQL <code>UNKNOWN</code>).
	 *
	 * @param context
	 *        See {@link #buildExpression(EvalContext)}.
	 * @throws CompiledValue.IncompatibleTypes
	 *         See {@link #buildExpression(EvalContext)}.
	 */
	public Expression buildIsNull(EvalContext context) throws CompiledValue.IncompatibleTypes {
		return ExpressionFactory.isNull(buildExpression(context));
	}

	/**
	 * Creates an {@link Expression} that is true exactly when the value of
	 * {@link #eval(TLObject, EvalContext)} is equal to <code>null</code> in TL-Script, and false
	 * otherwise (never SQL <code>UNKNOWN</code>).
	 *
	 * <p>
	 * In contrast to {@link #buildIsNull(EvalContext)}, this includes the empty text.
	 * </p>
	 *
	 * @param context
	 *        See {@link #buildExpression(EvalContext)}.
	 * @throws CompiledValue.IncompatibleTypes
	 *         See {@link #buildExpression(EvalContext)}.
	 *
	 * @see IsEqual#equals(Object, Object)
	 */
	public Expression buildEqualsNull(EvalContext context) throws CompiledValue.IncompatibleTypes {
		return buildIsNull(context);
	}

	/**
	 * Creates an {@link Expression} to be used as operand of a comparison in the database.
	 *
	 * <p>
	 * The resulting expression represents the value of {@link #eval(TLObject, EvalContext)}
	 * whenever this value is not <code>null</code>. When it is <code>null</code>, the result is
	 * undefined; a caller must check {@link #buildIsNull(EvalContext)} for this case.
	 * </p>
	 *
	 * @param context
	 *        See {@link #buildExpression(EvalContext)}.
	 * @throws CompiledValue.IncompatibleTypes
	 *         See {@link #buildExpression(EvalContext)}.
	 */
	public Expression buildValue(EvalContext context) throws CompiledValue.IncompatibleTypes {
		return buildExpression(context);
	}

	/**
	 * The negation of the given result of {@link #buildIsNull(EvalContext)}.
	 *
	 * <p>
	 * A boolean literal is negated directly, so that the result can be simplified by
	 * {@link ExpressionFactory#and(Expression, Expression)} and
	 * {@link ExpressionFactory#or(Expression, Expression)}.
	 * </p>
	 */
	protected static Expression notNull(Expression isNull) {
		if (ExpressionFactory.isLiteralTrue(isNull)) {
			return ExpressionFactory.literal(Boolean.FALSE);
		}
		if (ExpressionFactory.isLiteralFalse(isNull)) {
			return ExpressionFactory.literal(Boolean.TRUE);
		}
		return ExpressionFactory.not(isNull);
	}

	/**
	 * Method to execute when {@link #buildExpression(EvalContext)} fails.
	 * 
	 * @param item
	 *        The item from the source would be filtered by the expression.
	 */
	public abstract Object eval(TLObject item, EvalContext context);

	/**
	 * Whether the given value is no object of the model that is stored in the database.
	 *
	 * <p>
	 * An object that is not stored cannot take part in a database query: no stored row can be identical
	 * to it, and it has no table that could be used as the type of a query literal. A
	 * {@link KnowledgeItem} is not equal to the object of the model whose data it holds, but the
	 * database would find this object. A comparison with such a value must therefore be evaluated in
	 * memory.
	 * </p>
	 *
	 * @param value
	 *        The value to check, may be <code>null</code>.
	 *
	 * @see TLObject#tTransient()
	 */
	public static boolean isUnstored(Object value) {
		return value instanceof KnowledgeItem || value instanceof TLObject object && object.tTransient();
	}

	/**
	 * Whether the user may read everything the database reads to evaluate this condition on the hits of
	 * a query.
	 *
	 * <p>
	 * The database checks no rights. The result is only the same as that of the evaluation in memory, if
	 * no read is denied on any hit, and if each reference whose value matters leads to objects the user
	 * may discover: in memory, a reference to any other object has no value.
	 * </p>
	 *
	 * @param rights
	 *        The rights of the user on the hits.
	 * @param context
	 *        The context to resolve variables.
	 * @return <code>false</code>, if the single hits must be evaluated in memory.
	 */
	public abstract boolean isReadable(QueryRights rights, EvalContext context);

	/**
	 * The references with a known target on each object fulfilling this condition.
	 *
	 * @param references
	 *        The references already known.
	 * @param context
	 *        The context to resolve variables.
	 * @return The given references, extended by the ones this condition requires to be equal to a
	 *         certain object.
	 */
	public ReferenceContext addFixedReferences(ReferenceContext references, EvalContext context) {
		return references;
	}

	/**
	 * Whether the database can compare this value with a text of the given length exactly like a script.
	 */
	boolean isTextComparable(int length) {
		return true;
	}

	/**
	 * Whether this value is the same for all hits, so that it can be
	 * {@link #eval(TLObject, EvalContext) evaluated} without a hit.
	 */
	boolean isConstant() {
		return false;
	}

}
