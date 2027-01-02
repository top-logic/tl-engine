/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.model.search.expr.compile.eval;

import java.util.Collection;

import com.top_logic.basic.NamedConstant;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.search.ExpressionFactory;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.db2.expr.visit.PolymorphicTypeComputation;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.Access;
import com.top_logic.model.search.expr.And;
import com.top_logic.model.search.expr.CompareOp;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.IsEqual;
import com.top_logic.model.search.expr.Not;
import com.top_logic.model.search.expr.Or;

/**
 * Value whose {@link #buildExpression(EvalContext) expression} is a literal with an argument from
 * the {@link EvalContext}.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class Variable extends CompiledValue {

	private MetaObject _type = MOPrimitive.INVALID_TYPE;

	private final NamedConstant _key;

	/**
	 * Creates a new {@link Variable}.
	 * 
	 * @param key
	 *        {@link NamedConstant} to fetch the actual value as database argument from the
	 *        {@link EvalContext}.
	 */
	public Variable(NamedConstant key) {
		_key = key;
	}

	@Override
	public Value processEquals(IsEqual orig, Value other) {
		if (!other.hasInterpretedPart()) {
			CompiledValue otherCompiled = other.compiled();
			if (!notifyExpectedCompiledType(otherCompiled.compiledType())) {
				return new InterpretedExpression(orig);
			}
			return CompiledEquals.create(orig, this, otherCompiled);
		}
		return new InterpretedExpression(orig);
	}

	@Override
	public Value processCompareOp(CompareOp orig, Value other) {
		if (!other.hasInterpretedPart()) {
			CompiledValue otherCompiled = other.compiled();
			if (!notifyExpectedCompiledType(otherCompiled.compiledType())) {
				return new InterpretedExpression(orig);
			}
			if (!CompiledCompareOp.supportsCompiledCompare(otherCompiled.compiledType())) {
				// Ordering of non-numeric/temporal types (e.g. strings) would use the database
				// collation, which may differ from the in-memory comparison. Keep it interpreted.
				return new InterpretedExpression(orig);
			}
			return new CompiledCompareOp(this, otherCompiled, orig.kind());
		}
		return new InterpretedExpression(orig);
	}

	@Override
	public Value processAccess(Access orig, TLStructuredTypePart part, ReadChecks readChecks) {
		return new InterpretedExpression(orig);
	}

	@Override
	public Value processNot(Not orig) {
		if (!notifyExpectedCompiledType(MOPrimitive.BOOLEAN)) {
			return new InterpretedExpression(orig);
		}
		return new CompiledNot(this);
	}

	@Override
	public Value processOr(Or orig, Value other) {
		if (!notifyExpectedCompiledType(MOPrimitive.BOOLEAN)) {
			return new InterpretedExpression(orig);
		}
		if (!other.hasInterpretedPart()) {
			CompiledValue otherCompiled = other.compiled();
			if (!otherCompiled.notifyExpectedCompiledType(MOPrimitive.BOOLEAN)) {
				return new InterpretedExpression(orig);
			}
			return new CompiledOr(this, otherCompiled);
		}
		return CombinedAndValue.or(orig, this, other);
	}

	@Override
	public Value processAnd(And orig, Value other) {
		if (!notifyExpectedCompiledType(MOPrimitive.BOOLEAN)) {
			return new InterpretedExpression(orig);
		}
		CompiledValue compiledAnd;
		CompiledValue otherCompiled = other.compiled();
		if (otherCompiled != null) {
			if (!otherCompiled.notifyExpectedCompiledType(MOPrimitive.BOOLEAN)) {
				return new InterpretedExpression(orig);
			}
			compiledAnd = new CompiledAnd(compiled(), otherCompiled);
		} else {
			compiledAnd = compiled();
		}

		if (other.hasInterpretedPart()) {
			return new CombinedAndValue(compiledAnd, other.interpreted());
		} else {
			return compiledAnd;
		}
	}

	@Override
	public MetaObject compiledType() {
		return _type;
	}

	@Override
	public boolean notifyExpectedCompiledType(MetaObject type) {
		if (_type == MOPrimitive.INVALID_TYPE) {
			_type = type;
			return true;
		}
		return _type.isSubtypeOf(type);
	}

	/**
	 * Builds a literal with the value of the variable.
	 *
	 * <p>
	 * There is no literal for <code>null</code>. A <code>null</code> boolean is <code>false</code>
	 * in a condition. In any other position, the comparison with a <code>null</code> variable must
	 * be resolved with {@link #buildIsNull(EvalContext)}; otherwise it is evaluated in memory.
	 * </p>
	 *
	 * <p>
	 * A number of another type than the column is converted to the type of the column like a constant,
	 * see {@link CompiledLiteral#notifyExpectedCompiledType(MetaObject)}. If this is not possible without
	 * loss, e.g. for a fraction compared with an integer column, the comparison is evaluated in memory.
	 * </p>
	 */
	@Override
	public Expression buildExpression(EvalContext context) throws CompiledValue.IncompatibleTypes {
		Object argument = value(context);
		if (argument == null) {
			if (compiledType() == MOPrimitive.BOOLEAN) {
				return ExpressionFactory.literal(Boolean.FALSE);
			}
			throw new CompiledValue.IncompatibleTypes();
		}
		if (CompiledValue.isUnstored(argument) || CompiledLiteral.isSpecialNumber(argument)) {
			throw new CompiledValue.IncompatibleTypes();
		}
		MetaObject argumentType = PolymorphicTypeComputation.getLiteralType(argument);
		if (!KBUtils.typeSystem(context.getKnowledgeBase()).hasCommonInstances(compiledType(), argumentType)) {
			Object adapted = CompiledLiteral.adaptNumber(argument, compiledType());
			if (adapted == null) {
				throw new CompiledValue.IncompatibleTypes();
			}
			argument = adapted;
		}
		return ExpressionFactory.literal(argument);
	}

	@Override
	public Expression buildIsNull(EvalContext context) {
		return ExpressionFactory.literal(Boolean.valueOf(value(context) == null));
	}

	/**
	 * {@inheritDoc}
	 *
	 * @implNote A collection is not supported by the database: an empty one is equal to
	 *           <code>null</code>, but not to an empty text.
	 */
	@Override
	public Expression buildEqualsNull(EvalContext context) throws CompiledValue.IncompatibleTypes {
		Object value = value(context);
		if (value instanceof Collection<?>) {
			throw new CompiledValue.IncompatibleTypes();
		}
		return ExpressionFactory.literal(Boolean.valueOf(IsEqual.equals(value, null)));
	}

	@Override
	public Object eval(TLObject item, EvalContext context) {
		return value(context);
	}

	private Object value(EvalContext context) {
		return context.getVar(key());
	}

	@Override
	public boolean needsEvalContext() {
		return true;
	}

	/**
	 * The key to get the literal value from the {@link EvalContext}.
	 */
	public NamedConstant key() {
		return _key;
	}

	@Override
	public boolean isReadable(QueryRights rights, EvalContext context) {
		return true;
	}

	@Override
	boolean isConstant() {
		return true;
	}

}
