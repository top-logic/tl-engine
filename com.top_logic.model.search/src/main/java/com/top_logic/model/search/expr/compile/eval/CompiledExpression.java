/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.compile.eval;

import java.util.Collection;
import java.util.Set;

import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.StorageImplementation;
import com.top_logic.element.meta.kbbased.storage.ColumnStorage;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.Access;
import com.top_logic.model.search.expr.And;
import com.top_logic.model.search.expr.CompareOp;
import com.top_logic.model.search.expr.IsEqual;
import com.top_logic.model.search.expr.Not;
import com.top_logic.model.search.expr.Or;

/**
 * {@link Value} that represents an expression that can be completely compiled to a database query.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public abstract class CompiledExpression extends CompiledValue {

	private MetaObject _type;

	/**
	 * Creates a {@link CompiledExpression}.
	 *
	 * @param type
	 *        The table type of this compiled value.
	 */
	public CompiledExpression(MetaObject type) {
		if (type == MOPrimitive.INVALID_TYPE) {
			throw new IllegalArgumentException();
		}
		updateCompiledType(type);
	}

	/**
	 * Updates {@link #compiledType()} with the given type.
	 */
	protected void updateCompiledType(MetaObject type) {
		_type = type;
	}

	@Override
	public Value processEquals(IsEqual orig, Value other) {
		if (!other.hasInterpretedPart()) {
			CompiledValue otherCompiled = other.compiled();
			if (!otherCompiled.notifyExpectedCompiledType(_type)) {
				return new InterpretedExpression(orig);
			}
			return CompiledEquals.create(orig, this, otherCompiled);
		} else if (other instanceof NullLiteral) {
			return new CompiledIsNull(this);
		}
		return new InterpretedExpression(orig);
	}

	@Override
	public Value processCompareOp(CompareOp orig, Value other) {
		if (!other.hasInterpretedPart()) {
			CompiledValue otherCompiled = other.compiled();
			if (!otherCompiled.notifyExpectedCompiledType(_type)) {
				return new InterpretedExpression(orig);
			}
			if (!CompiledCompareOp.supportsCompiledCompare(_type)) {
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
	 * Compiles the access to an attribute stored in a column of the table of this value.
	 *
	 * <p>
	 * The access is only compiled, if the database reads the same value as a script from each object of
	 * the {@link #concreteTypes() concrete types} of this value.
	 * </p>
	 *
	 * <p>
	 * An access with a read check ({@link ReadChecks#applies(Access)}) is compiled without the
	 * check: the database sees the stored value, where the interpreted access throws the
	 * {@link com.top_logic.model.search.expr.ReadDenied} signal. The compilation records the access
	 * ({@link ReadChecks#notifyCompiledSecuredAccess()}), and the filter compiler evaluates the whole
	 * filter function on each database hit once more. This is exact: an object the interpreted
	 * filter keeps was evaluated without a denied read, so the database computes the same over the
	 * stored values and delivers it; every other database hit is dropped by the evaluation in
	 * memory.
	 * </p>
	 *
	 * <p>
	 * The argument requires that the compiled condition sees the values the interpreted evaluation
	 * sees, except where the interpreted evaluation throws:
	 * </p>
	 * <ul>
	 * <li>A reference access with a read check stays interpreted ({@link ReadChecks#notifyPrevented()
	 * a variant without read checks} is compiled instead). The interpreted access delivers only
	 * discoverable targets; for a hidden target it delivers <code>null</code> without throwing, while
	 * the database compares the stored target. A database condition such as
	 * {@code x.get(X#ref) == null} would therefore drop objects the interpreted filter keeps, which
	 * the evaluation in memory cannot repair. For the same reason, no access on a navigated object is
	 * compiled with read checks: the navigation is such a reference access.</li>
	 * <li>A secured access may only be compiled if no catch point of the
	 * {@link com.top_logic.model.search.expr.ReadDenied} signal lies between it and the outermost
	 * compiled filter. An inner filter, {@code map}, {@code flatMap}, {@code groupBy},
	 * {@code indexBy}, {@code try}, a template part or the implicit flat-map of an access on a
	 * collection turns the signal into a value (a dropped element, a fallback, a placeholder). Under
	 * {@code isEmpty()} or a negation, the interpreted filter could then keep an object whose stored
	 * value the database condition rejects. Today, the filter compiler compiles none of these
	 * expressions: they stay interpreted as a whole, together with the accesses they contain. An
	 * extension of the compiler must keep it that way for accesses with read checks.</li>
	 * </ul>
	 */
	@Override
	public Value processAccess(Access orig, TLStructuredTypePart part, ReadChecks readChecks) {
		if (!part.tValid()) {
			// The attribute was deleted since the expression was created. Only an evaluation of the access fails.
			return new InterpretedExpression(orig);
		}
		boolean secured = readChecks.applies(orig);
		if (secured && part instanceof TLReference) {
			readChecks.notifyPrevented();
			return new InterpretedExpression(orig);
		}
		if (_type instanceof MOStructure) {
			MOStructure tableType = (MOStructure) _type;

			StorageImplementation storageImplementation = AttributeOperations.getStorageImplementation(part);
			if (storageImplementation instanceof ColumnStorage columnStorage) {
				MOAttribute attr = tableType.getAttributeOrNull(columnStorage.getStorageAttribute(tableType));
				ColumnValues values = attr == null ? ColumnValues.DIFFERENT : ColumnValues.of(concreteTypes(), part, attr);
				if (values != ColumnValues.DIFFERENT) {
					switch (part.getModelKind()) {
						case PROPERTY:
						case REFERENCE:
							if (secured) {
								readChecks.notifyCompiledSecuredAccess();
							}
							return new CompiledAttributeAccess(part, attr, values, this);
						default:
							break;
					}
				}
			}
		}
		return new InterpretedExpression(orig);
	}

	@Override
	public Value processAnd(And orig, Value other) {
		if (_type != MOPrimitive.BOOLEAN) {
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
	public Value processOr(Or orig, Value other) {
		if (_type != MOPrimitive.BOOLEAN) {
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
	public Value processNot(Not orig) {
		return new CompiledNot(this);
	}

	@Override
	public boolean notifyExpectedCompiledType(MetaObject type) {
		return _type.isSubtypeOf(type);
	}

	@Override
	public MetaObject compiledType() {
		return _type;
	}

	/**
	 * The concrete types of the objects this value represents, empty, if they are not known.
	 */
	Collection<TLClass> concreteTypes() {
		return Set.of();
	}

}
