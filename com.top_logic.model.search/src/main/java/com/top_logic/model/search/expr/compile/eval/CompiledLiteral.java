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
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.CompareOp;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.IsEqual;

/**
 * {@link CompiledExpression} representing a {@link ExpressionFactory#literal(Object)}.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class CompiledLiteral extends CompiledExpression {

	/**
	 * Largest magnitude of an integer that is exactly representable as a {@code double} (2^53 - 1).
	 *
	 * <p>
	 * TL-Script integer literals are {@code double}s and the interpreted comparison against a
	 * {@code long} column happens in {@code double}. Only within this range do a {@code long} and a
	 * {@code double} comparison agree for every column value, so only here may a {@code long} literal
	 * be adapted for SQL delegation (see {@link #adaptNumber(Object, MetaObject)}).
	 * </p>
	 */
	private static final long MAX_SAFE_INTEGER = (1L << 53) - 1;

	private Object _literal;

	/**
	 * Creates a new {@link CompiledLiteral}.
	 * 
	 * @param type
	 *        Type of the literal.
	 * @param literal
	 *        The literal value.
	 */
	public CompiledLiteral(MetaObject type, Object literal) {
		super(type);
		_literal = literal;
	}

	@Override
	public Expression buildExpression(EvalContext context) {
		return ExpressionFactory.literal(_literal);
	}

	@Override
	public Expression buildIsNull(EvalContext context) {
		return ExpressionFactory.literal(Boolean.FALSE);
	}

	@Override
	public Expression buildEqualsNull(EvalContext context) {
		return ExpressionFactory.literal(Boolean.valueOf(IsEqual.equals(_literal, null)));
	}

	@Override
	public Object eval(TLObject item, EvalContext context) {
		return _literal;
	}

	@Override
	public Value processEquals(IsEqual orig, Value other) {
		if (!(other instanceof CompiledLiteral)) {
			// equals is symmetric. This literal may hold a double by automatic type conversion
			// actual a integer was meant.
			return other.processEquals(orig, this);
		}
		return super.processEquals(orig, other);
	}

	@Override
	public Value processCompareOp(CompareOp orig, Value other) {
		if (!other.hasInterpretedPart()) {
			CompiledValue otherCompiled = other.compiled();
			if (!this.notifyExpectedCompiledType(otherCompiled.compiledType())) {
				return new InterpretedExpression(orig);
			}
			if (!CompiledCompareOp.supportsCompiledCompare(compiledType())) {
				// Ordering of non-numeric/temporal types (e.g. strings) would use the database
				// collation, which may differ from the in-memory comparison. Keep it interpreted.
				return new InterpretedExpression(orig);
			}
			return new CompiledCompareOp(this, otherCompiled, orig.kind());
		} else if (other instanceof NullLiteral) {
			// Comparison with null always leads to null
			return other;
		}
		return new InterpretedExpression(orig);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * In addition to the plain subtype check, this may <em>adapt</em> the numeric literal to the
	 * expected type and {@link #updateCompiledType(MetaObject) update} its {@link #compiledType()}.
	 * This reverses the automatic {@link Double} normalization that TL-Script applies to numeric
	 * literals (a literal {@code 1000} is a {@link Double}), so that a comparison against a typed
	 * database column (e.g. an {@code Integer} column) can be delegated to the database. The literal
	 * is converted to the boxed type matching the target column type, so that the knowledge base
	 * builds a compatible SQL comparison.
	 * </p>
	 *
	 * <p>
	 * The adaptation only happens when it is <em>value-preserving</em>: to an integer type only for
	 * an integral value within the target range, to {@link Float} only when the value is exactly
	 * representable as a {@code float}. Otherwise the literal is left unchanged and {@code false} is
	 * returned so that the comparison stays in the interpreted evaluation. Because both the
	 * interpreted evaluation and SQL compare numbers by value, the value-preserving adaptation keeps
	 * both paths consistent.
	 * </p>
	 *
	 * <p>
	 * Note: This is a mutating operation. It is expected to be called at most once per literal (as
	 * the operand of a single comparison) while its {@link Value} tree is being compiled.
	 * </p>
	 */
	@Override
	public boolean notifyExpectedCompiledType(MetaObject type) {
		if (isSpecialNumber(_literal)) {
			return false;
		}
		if (super.notifyExpectedCompiledType(type)) {
			return true;
		}
		Object adapted = adaptNumber(_literal, type);
		if (adapted == null) {
			return false;
		}
		_literal = adapted;
		updateCompiledType(type);
		return true;
	}

	/**
	 * Whether the database compares the given value with another result than a script: in memory, a
	 * negative zero is smaller than zero, and not every database has a representation for an infinite
	 * value or for {@link Double#NaN}.
	 */
	static boolean isSpecialNumber(Object value) {
		if (!(value instanceof Double || value instanceof Float)) {
			return false;
		}
		double number = ((Number) value).doubleValue();
		return !Double.isFinite(number) || Double.compare(number, -0.0) == 0;
	}

	/**
	 * Value-preserving conversion of the given value to the boxed type matching the given target
	 * column type.
	 * 
	 * @return {@code null} if the value is no number, or cannot be represented without loss.
	 */
	static Object adaptNumber(Object value, MetaObject targetType) {
		if (!(value instanceof Number number) || !(targetType instanceof MOPrimitive primitive)) {
			return null;
		}
		return adaptNumber(number.doubleValue(), primitive);
	}

	private static Object adaptNumber(double value, MOPrimitive targetType) {
		switch (targetType.getDefaultSQLType()) {
			case BYTE:
				return isExactWithinIntRange(value, Byte.MIN_VALUE, Byte.MAX_VALUE) ? Byte.valueOf((byte) value) : null;
			case SHORT:
				return isExactWithinIntRange(value, Short.MIN_VALUE, Short.MAX_VALUE) ? Short.valueOf((short) value)
					: null;
			case INT:
				return isExactWithinIntRange(value, Integer.MIN_VALUE, Integer.MAX_VALUE) ? Integer.valueOf((int) value)
					: null;
			case LONG:
				// Only adapt within the range where a long and a double comparison agree for every
				// column value. Beyond MAX_SAFE_INTEGER the interpreted comparison (which happens in
				// double, as the literal is a double) and the exact long comparison in SQL would
				// diverge, and (long) (double) Long.MAX_VALUE would even saturate. Larger literals
				// return null and fall back to interpreted evaluation.
				return isExactWithinIntRange(value, -MAX_SAFE_INTEGER, MAX_SAFE_INTEGER) ? Long.valueOf((long) value)
					: null;
			case FLOAT:
				// A range check is not sufficient here: a double within the float range is generally
				// not representable as a float, so narrowing would lose precision and the compiled
				// comparison would differ from the interpreted one. Only accept values that survive
				// the round-trip through float unchanged.
				@SuppressWarnings("cast")
				double roundTrip = (double) (float) value;
				return roundTrip == value ? Float.valueOf((float) value) : null;
			case DOUBLE:
				return Double.valueOf(value);
			default:
				return null;
		}
	}

	/**
	 * Whether the given value is an integer (no fractional part) that lies within the inclusive
	 * range {@code [min, max]} and can therefore be represented in the target integer type without
	 * loss.
	 */
	private static boolean isExactWithinIntRange(double value, long min, long max) {
		return value == Math.floor(value) && value >= min && value <= max;
	}

	@Override
	public boolean needsEvalContext() {
		return false;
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
