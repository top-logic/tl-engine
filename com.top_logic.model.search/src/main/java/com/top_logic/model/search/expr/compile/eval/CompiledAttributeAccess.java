/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */

package com.top_logic.model.search.expr.compile.eval;

import static com.top_logic.knowledge.search.ExpressionFactory.*;

import java.sql.SQLException;
import java.util.Collection;

import com.top_logic.basic.sql.DBHelper;
import com.top_logic.basic.sql.DBType;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.meta.MOReference.HistoryType;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBaseRuntimeException;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLReference;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.dob.meta.MOReference.ReferencePart;
import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.search.ExpressionFactory;
import com.top_logic.knowledge.search.InternalExpressionFactory;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.EvalContext;

/**
 * {@link CompiledExpression} representing the access to an attribute in the database.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class CompiledAttributeAccess extends CompiledExpression {

	private final CompiledValue _base;

	private final MOAttribute _attribute;

	private final TLStructuredTypePart _part;

	private final ColumnValues _values;

	/**
	 * Creates a new {@link CompiledAttributeAccess}.
	 *
	 * @param part
	 *        The accessed attribute.
	 * @param attr
	 *        The column storing the attribute.
	 * @param values
	 *        How the values in the column are read.
	 * @param base
	 *        The object the attribute is read from.
	 */
	CompiledAttributeAccess(TLStructuredTypePart part, MOAttribute attr, ColumnValues values, CompiledValue base) {
		super(attr.getMetaObject());
		_part = part;
		_attribute = attr;
		_values = values;
		_base = base;
	}

	@Override
	public boolean needsEvalContext() {
		return _base.needsEvalContext();
	}

	@Override
	public Expression buildExpression(EvalContext context) throws CompiledValue.IncompatibleTypes {
		Expression contextExpression = _base.buildExpression(context);
		switch (_part.getModelKind()) {
			case PROPERTY: {
				return InternalExpressionFactory.attributeTyped(contextExpression, _attribute);
			}
			case REFERENCE: {
				return InternalExpressionFactory.referenceTyped(contextExpression, (MOReference) _attribute);
			}
			default: {
				throw new IllegalArgumentException();
			}
		}
	}

	@Override
	public Expression buildIsNull(EvalContext context) throws CompiledValue.IncompatibleTypes {
		if (_values == ColumnValues.NULL_IS_FALSE) {
			// Only the access to a missing object has no value.
			return _base.buildIsNull(context);
		}
		return super.buildIsNull(context);
	}

	@Override
	public Expression buildEqualsNull(EvalContext context) throws CompiledValue.IncompatibleTypes {
		Expression isNull = buildIsNull(context);
		if (!isText(compiledType())) {
			return isNull;
		}
		return or(isNull, eqText(buildExpression(context), ExpressionFactory.literal("")));
	}

	@Override
	public Expression buildCondition(EvalContext context) throws CompiledValue.IncompatibleTypes {
		if (_values == ColumnValues.NULL_IS_FALSE) {
			Expression value = buildExpression(context);
			return and(not(isNull(value)), value);
		}
		return super.buildCondition(context);
	}

	@Override
	public Expression buildValue(EvalContext context) throws CompiledValue.IncompatibleTypes {
		if (_values == ColumnValues.NULL_IS_FALSE) {
			if (!(_base instanceof CompiledContext)) {
				// An empty column cannot be told from a missing object.
				throw new CompiledValue.IncompatibleTypes();
			}
			return buildCondition(context);
		}
		return super.buildValue(context);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * This is not the case for a text the database stores as large object.
	 * </p>
	 */
	@Override
	boolean isTextComparable(int length) {
		if (!isText(compiledType())) {
			return true;
		}
		DBAttribute column = (DBAttribute) _attribute;
		if (compiledType() != MOPrimitive.STRING || column.getSQLType() != DBType.STRING) {
			return false;
		}
		DBHelper dialect = dialect();
		boolean mandatory = column.isSQLNotNull();
		return dialect.isComparable(DBType.STRING, column.getSQLSize(), 0, mandatory, column.isBinary())
			&& dialect.isComparable(DBType.STRING, Math.max(length, column.getSQLSize()), 0, mandatory, false);
	}

	private DBHelper dialect() {
		try {
			return KBUtils.getConnectionPool(_part.tKnowledgeBase()).getSQLDialect();
		} catch (SQLException ex) {
			throw new KnowledgeBaseRuntimeException(ex);
		}
	}

	private static boolean isText(MetaObject type) {
		return type instanceof MOPrimitive primitive && switch (primitive.getDefaultSQLType()) {
			case CHAR, STRING, CLOB -> true;
			default -> false;
		};
	}

	@Override
	Collection<TLClass> concreteTypes() {
		return _part instanceof TLReference reference ? QueryRights.targetTypes(reference) : super.concreteTypes();
	}

	@Override
	public Object eval(TLObject item, EvalContext context) {
		// The base may navigate from the filtered item to another object, e.g. over a reference.
		TLObject self = (TLObject) _base.eval(item, context);
		if (self == null) {
			return null;
		}
		return self.tValue(_part);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * For a reference, this includes that the user may discover all of its targets, since its value may
	 * be tested or navigated.
	 * </p>
	 */
	@Override
	public boolean isReadable(QueryRights rights, EvalContext context) {
		return isAttributeReadable(rights, context)
			&& !(_part instanceof TLReference reference && !rights.canDiscoverTargets(reference));
	}

	/**
	 * Whether the user may read the accessed attribute on each object it is read from, regardless of
	 * the targets of a reference.
	 */
	public boolean isAttributeReadable(QueryRights rights, EvalContext context) {
		if (_base instanceof CompiledContext) {
			return rights.canReadOnHits(_part);
		}
		return _base instanceof CompiledAttributeAccess access
			&& access._part instanceof TLReference reference
			&& access.isReadable(rights, context)
			&& rights.canRead(QueryRights.targetTypes(reference), _part);
	}

	/**
	 * Whether the column holds integers.
	 */
	public boolean isInteger() {
		return compiledType() instanceof MOPrimitive primitive && switch (primitive.getDefaultSQLType()) {
			case BYTE, SHORT, INT, LONG -> true;
			default -> false;
		};
	}

	/**
	 * Whether the column holds floating point numbers with the precision of the numbers in memory.
	 */
	public boolean isDouble() {
		return compiledType() instanceof MOPrimitive primitive && primitive.getDefaultSQLType() == DBType.DOUBLE;
	}

	/**
	 * Whether objects with the same {@link #buildGroupKey() group key} have the same value.
	 *
	 * <p>
	 * This is not the case for floating point numbers, since zero has two representations, for a text
	 * the database cannot compare or whose empty value it does not distinguish from <code>null</code>, and
	 * for a reference that needs more than an identifier.
	 * </p>
	 */
	public boolean isGroupable() {
		if (!(_base instanceof CompiledContext)) {
			return false;
		}
		if (_part instanceof TLReference) {
			return isCurrentReference() && ((MOReference) _attribute).getColumn(ReferencePart.branch) == null;
		}
		return compiledType() instanceof MOPrimitive primitive && switch (primitive.getDefaultSQLType()) {
			case BOOLEAN, BYTE, SHORT, INT, LONG, DATE, TIME, DATETIME -> true;
			case STRING -> isTextComparable(0) && dialect().supportsEmptyText();
			default -> false;
		};
	}

	/**
	 * The value by which the database can group the objects.
	 *
	 * @see #isGroupable()
	 */
	public Expression buildGroupKey() {
		return _part instanceof TLReference
			? InternalExpressionFactory.referenceTyped((MOReference) _attribute, ReferencePart.name)
			: InternalExpressionFactory.attributeTyped(_attribute);
	}

	/**
	 * The reference of the hit whose target is the value of this access, <code>null</code>, if this is
	 * no such access.
	 */
	TLReference referenceOfHit() {
		return _base instanceof CompiledContext && _part instanceof TLReference reference ? reference : null;
	}

	/**
	 * Whether this is the access to a reference to current objects.
	 */
	boolean isCurrentReference() {
		return _part instanceof TLReference reference && reference.getHistoryType() == HistoryType.CURRENT;
	}

}
