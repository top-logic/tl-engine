/*
 * SPDX-FileCopyrightText: 2012 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2.expr.transform.sql;

import static com.top_logic.basic.db.sql.SQLFactory.*;
import static com.top_logic.knowledge.service.db2.expr.transform.sql.DBSQLFactory.*;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.UnreachableAssertion;
import com.top_logic.basic.col.Mapping;
import com.top_logic.basic.col.Mappings;
import com.top_logic.basic.col.TupleFactory.Tuple;
import com.top_logic.basic.db.sql.Conversion;
import com.top_logic.basic.db.sql.SQLBoolean;
import com.top_logic.basic.db.sql.SQLExpression;
import com.top_logic.basic.db.sql.SQLFactory;
import com.top_logic.basic.db.sql.SQLTableReference;
import com.top_logic.basic.sql.DBType;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.MetaObject.Kind;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.dob.meta.IdentifiedObject;
import com.top_logic.dob.meta.MOCollection;
import com.top_logic.dob.meta.MOTuple;
import com.top_logic.dob.sql.DBAttribute;
import com.top_logic.knowledge.search.AllOf;
import com.top_logic.knowledge.search.AnyOf;
import com.top_logic.knowledge.search.Attribute;
import com.top_logic.knowledge.search.BinaryOperation;
import com.top_logic.knowledge.search.ContextAccess;
import com.top_logic.knowledge.search.CrossProduct;
import com.top_logic.knowledge.search.Eval;
import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.search.ExpressionTuple;
import com.top_logic.knowledge.search.ExpressionVisitor;
import com.top_logic.knowledge.search.Filter;
import com.top_logic.knowledge.search.Flex;
import com.top_logic.knowledge.search.GetEntry;
import com.top_logic.knowledge.search.HasType;
import com.top_logic.knowledge.search.InSet;
import com.top_logic.knowledge.search.InstanceOf;
import com.top_logic.knowledge.search.Intersection;
import com.top_logic.knowledge.search.IsCurrent;
import com.top_logic.knowledge.search.Literal;
import com.top_logic.knowledge.search.MapTo;
import com.top_logic.knowledge.search.Matches;
import com.top_logic.knowledge.search.None;
import com.top_logic.knowledge.search.Operator;
import com.top_logic.knowledge.search.Parameter;
import com.top_logic.knowledge.search.Reference;
import com.top_logic.knowledge.search.RequestedHistoryContext;
import com.top_logic.knowledge.search.SetExpression;
import com.top_logic.knowledge.search.SetExpressionVisitor;
import com.top_logic.knowledge.search.SetLiteral;
import com.top_logic.knowledge.search.SetParameter;
import com.top_logic.knowledge.search.Substraction;
import com.top_logic.knowledge.search.TypeCheck;
import com.top_logic.knowledge.search.UnaryOperation;
import com.top_logic.knowledge.search.Union;
import com.top_logic.knowledge.service.db2.expr.sym.DataSymbol;
import com.top_logic.knowledge.service.db2.expr.sym.FlexAttributeSymbol;
import com.top_logic.knowledge.service.db2.expr.sym.ItemSymbol;
import com.top_logic.knowledge.service.db2.expr.sym.NullSymbol;
import com.top_logic.knowledge.service.db2.expr.sym.ReferenceSymbol;
import com.top_logic.knowledge.service.db2.expr.sym.RowAttributeSymbol;
import com.top_logic.knowledge.service.db2.expr.sym.Symbol;
import com.top_logic.knowledge.service.db2.expr.sym.SymbolVisitor;

/**
 * {@link ExpressionVisitor} that creates an {@link SQLExpression} which evaluate the
 * {@link Expression} within the database.
 * 
 * <p>
 * {@link SetExpressionVisitor} that creates an {@link SQLExpression} which evaluates to each member
 * of the {@link SetExpression} within the database (for {@link SetExpression}s of primitive type).
 * </p>
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
class ExpressionEvaluator implements ExpressionVisitor<SQLExpression, Void>,
		SetExpressionVisitor<SQLExpression, Void> {

	private static final Void none = null;

	static final Mapping<Object, SQLExpression> ITEM_TO_TUPLE_MAPPING = new Mapping<>() {

		@Override
		public SQLExpression map(Object input) {
			if (input instanceof IdentifiedObject) {
				input = ((IdentifiedObject) input).tId();
			}
			return ReferenceSymbol.newTuple((ObjectKey) input);
		}
	};

	private static final Conversion ITEM_TO_TUPLE_CONVERSION = new Conversion() {
		@Override
		public Object convert(Object argument, Map<String, Integer> argumentIndexByName, Object[] arguments) {
			return Mappings.map(ITEM_TO_TUPLE_MAPPING, (Collection<?>) argument);
		}
	};

	private final SymbolVisitor<SQLExpression, Void> _dereferencer;

	private final JoinBuilder _joinBuilder;

	private ReferenceAccess _referenceAccess = new ReferenceAccess();

	private final JoinCollector _joinCollector;

	private final WhereBuilder _whereBuilder;

	private final SymbolVisitor<SQLExpression, Symbol> _symbolMatcher;

	/**
	 * How the result of the currently visited {@link Expression} is used in the currently built
	 * <code>SELECT</code>.
	 */
	private ConditionUse _use = ConditionUse.VALUE;

	public ExpressionEvaluator(JoinCollector joinCollector,
			JoinBuilder joinBuilder,
			SymbolVisitor<SQLExpression, Symbol> symbolMatcher,
			SymbolVisitor<SQLExpression, Void> dereferencer, WhereBuilder whereBuilder) {
		_joinCollector = joinCollector;
		_joinBuilder = joinBuilder;
		_symbolMatcher = symbolMatcher;
		_dereferencer = dereferencer;
		_whereBuilder = whereBuilder;
	}

	/**
	 * Evaluates the given filter that must be <code>true</code> for each result row.
	 */
	public SQLExpression evaluateCondition(Expression filter) {
		return evaluateTest(filter, ConditionUse.REQUIRED);
	}

	/**
	 * Evaluates the given expression whose result is processed further.
	 */
	public SQLExpression evaluateValue(Expression expr) {
		return evaluate(expr, ConditionUse.VALUE);
	}

	/**
	 * Evaluates the given boolean expression to an SQL condition.
	 * 
	 * <p>
	 * An expression that delivers a boolean value (e.g. a literal, a parameter or an attribute) is
	 * compared with <code>true</code>, because not all databases accept a value where a condition is
	 * expected.
	 * </p>
	 */
	private SQLExpression evaluateTest(Expression expr, ConditionUse use) {
		SQLExpression result = evaluate(expr, use);
		return isCondition(expr) ? result : eqSQL(result, literalBooleanValue(true));
	}

	private SQLExpression evaluate(Expression expr, ConditionUse use) {
		ConditionUse before = _use;
		_use = use;
		try {
			return expr.visit(this, none);
		} finally {
			_use = before;
		}
	}

	@Override
	public SQLExpression visitAttribute(Attribute expr, Void arg) {
		RowAttributeSymbol symbol = (RowAttributeSymbol) expr.getSymbol();
		return _dereferencer.visitRowAttributeSymbol(symbol, none);
	}

	@Override
	public SQLExpression visitFlex(Flex expr, Void arg) {
		FlexAttributeSymbol symbol = (FlexAttributeSymbol) expr.getSymbol();
		return _dereferencer.visitFlexAttributeSymbol(symbol, none);
	}

	@Override
	public SQLExpression visitGetEntry(GetEntry expr, Void arg) {
		Symbol symbol = expr.getSymbol();
		return symbol.visit(_dereferencer, none);
	}

	@Override
	public SQLExpression visitBinaryOperation(BinaryOperation expr, Void arg) {
		Operator symbol = expr.getOperator();
		Expression left = expr.getLeft();
		Expression right = expr.getRight();
		switch (symbol) {
			case AND: {
				SQLExpression leftSql = evaluateTest(left, _use);
				SQLExpression rightSql = evaluateTest(right, _use);
				return SQLFactory.and(leftSql, rightSql);
			}
			case OR: {
				SQLExpression leftSql = evaluateTest(left, _use);
				SQLExpression rightSql = evaluateTest(right, _use);
				return SQLFactory.or(leftSql, rightSql);
			}

			case EQCI:
				/* TODO: Ticket #18743: implement search case insensitive for databases which does
				 * not support case-(in)sensitive columns. */
			case EQBINARY: {
				MetaObject leftType = left.getPolymorphicType();

				switch (leftType.getKind()) {
					case NULL:
						return isCondition(right) ? SQLBoolean.FALSE : isNull(evaluateValue(right));
					case item:
					case alternative:
					case tuple: {
						Symbol leftSym = left.getSymbol();
						Symbol rightSym = right.getSymbol();

						return SQLBuilder.createMatch((ItemSymbol) leftSym, rightSym, true, true);
					}

					case primitive: {
						if (right.getPolymorphicType().getKind() == Kind.NULL) {
							return isCondition(left) ? SQLBoolean.FALSE : isNull(evaluateValue(left));
						}
						return createEquality(left, right);

					}

					default: {
						throw new UnreachableAssertion("Type kind must not be used: " + leftType.getKind());
					}
				}
			}

			case EQTEXT:
				return createTextEquality(left, right);

			case LT: {
				SQLExpression leftSql = evaluateValue(left);
				SQLExpression rightSql = evaluateValue(right);
				return lt(leftSql, rightSql);
			}
			case GT: {
				SQLExpression leftSql = evaluateValue(left);
				SQLExpression rightSql = evaluateValue(right);
				return gt(leftSql, rightSql);
			}
			case LE: {
				SQLExpression leftSql = evaluateValue(left);
				SQLExpression rightSql = evaluateValue(right);
				return le(leftSql, rightSql);
			}
			case GE: {
				SQLExpression leftSql = evaluateValue(left);
				SQLExpression rightSql = evaluateValue(right);
				return ge(leftSql, rightSql);
			}

			default:
				throw new UnreachableAssertion("No such operator: " + symbol);
		}
	}

	/**
	 * Test, whether the values of the given expressions of primitive type are equal.
	 */
	private SQLExpression createEquality(Expression left, Expression right) {
		SQLExpression leftSql = evaluateValue(left);
		SQLExpression rightSql = evaluateValue(right);
		if (isCondition(left)) {
			return createConditionEquality(leftSql, right, rightSql);
		} else if (isCondition(right)) {
			return createConditionEquality(rightSql, left, leftSql);
		} else {
			return eq(leftSql, rightSql);
		}
	}

	/**
	 * Test, whether the given texts are not <code>null</code> and have the same characters.
	 * 
	 * <p>
	 * The result is never <code>UNKNOWN</code>, so that it can be negated.
	 * </p>
	 */
	private SQLExpression createTextEquality(Expression left, Expression right) {
		if (left instanceof Literal) {
			return createLiteralEquality(right, textValue((Literal) left));
		} else if (right instanceof Literal) {
			return createLiteralEquality(left, textValue((Literal) right));
		}

		DBAttribute leftColumn = textColumn(left);
		DBAttribute rightColumn = textColumn(right);
		SQLExpression leftSql = evaluateValue(left);
		SQLExpression rightSql = evaluateValue(right);
		SQLExpression bothNotNull = and(not(isNull(copy(leftSql))), not(isNull(copy(rightSql))));
		if (leftColumn.isBinary() == rightColumn.isBinary()) {
			return and(bothNotNull, eqSQL(exactText(leftSql), exactText(rightSql)));
		}
		// Columns with different character sets are only comparable after a conversion.
		long size = Math.max(leftColumn.getSQLSize(), rightColumn.getSQLSize());
		return and(bothNotNull, eqSQL(exactUnicodeText(leftSql, size), exactUnicodeText(rightSql, size)));
	}

	/**
	 * Test, whether the text in the given column is the given one.
	 */
	private SQLExpression createLiteralEquality(Expression column, String text) {
		SQLExpression columnSql = evaluateValue(column);
		SQLExpression notNull = not(isNull(copy(columnSql)));
		if (text.isEmpty()) {
			// Not all databases have a literal for an empty text.
			return and(notNull, eqSQL(stringLength(columnSql), literalInteger(0)));
		}
		long columnSize = textColumn(column).getSQLSize();
		if (text.codePointCount(0, text.length()) > columnSize) {
			return SQLBoolean.FALSE;
		}

		// The plain comparison allows the database to use an index of the column.
		SQLExpression equal = eqSQL(copy(columnSql), literal(DBType.STRING, text));

		// The database represents a text sent to it not necessarily in the same way as the text in the
		// column. Therefore, both are converted to the same type.
		long size = Math.max(columnSize, text.length());
		SQLExpression exactlyEqual =
			eqSQL(exactUnicodeText(columnSql, size), exactUnicodeText(literal(DBType.STRING, text), size));
		return and(notNull, equal, exactlyEqual);
	}

	private static SQLExpression exactUnicodeText(SQLExpression text, long size) {
		return exactText(cast(text, DBType.STRING, size, 0, false));
	}

	private static String textValue(Literal literal) {
		return (String) literal.getValue();
	}

	private static DBAttribute textColumn(Expression expr) {
		return (DBAttribute) ((RowAttributeSymbol) expr.getSymbol()).getAttribute();
	}

	/**
	 * Test, whether the given condition has the given boolean value.
	 * 
	 * <p>
	 * Not all databases accept a condition as operand of a comparison. Therefore, the equality is
	 * expressed with logical operators.
	 * </p>
	 */
	private static SQLExpression createConditionEquality(SQLExpression condition, Expression value,
			SQLExpression valueSql) {
		SQLExpression isTrue;
		SQLExpression isFalse;
		if (isCondition(value)) {
			isTrue = valueSql;
			isFalse = not(copy(valueSql));
		} else {
			isTrue = eq(valueSql, literalBooleanValue(true));
			isFalse = eq(copy(valueSql), literalBooleanValue(false));
		}
		return or(and(condition, isTrue), and(not(copy(condition)), isFalse));
	}

	/**
	 * Whether the given expression is translated to an SQL condition instead of an SQL value.
	 */
	private static boolean isCondition(Expression expr) {
		if (expr instanceof Eval eval) {
			return isCondition(eval.getExpr());
		} else if (expr instanceof UnaryOperation operation) {
			return operation.getOperator() == Operator.NOT || operation.getOperator() == Operator.IS_NULL;
		} else {
			return expr instanceof BinaryOperation || expr instanceof InSet || expr instanceof TypeCheck
				|| expr instanceof IsCurrent;
		}
	}

	@Override
	public SQLExpression visitEval(Eval expr, Void arg) {
		return expr.getExpr().visit(this, arg);
	}

	@Override
	public SQLExpression visitInSet(InSet expr, Void arg) {
		SetExpression setExpr = expr.getSetExpr();
		if (setExpr instanceof SetLiteral) {
			SetLiteral literal = (SetLiteral) setExpr;
			Collection<? extends Object> literalValues = literal.getValues();
			if (literalValues.isEmpty()) {
				return SQLBoolean.FALSE;
			}
			return createInValues(expr, setExpr.visitSetExpr(this, arg));
		} else if (setExpr instanceof SetParameter) {
			return createInValues(expr, setExpr.visitSetExpr(this, arg));
		}
		
		Symbol setSymbol = setExpr.getSymbol();
		
		SQLTableReference setJoin = this._joinBuilder.createJoin(setExpr);
		
		if (_use != ConditionUse.REQUIRED) {
			/* The test must be decided for the set as a whole. When joining the set, its filter would
			 * be evaluated for each joined row separately. */
			return _joinCollector.createExists(setJoin,
				() -> and(createInSetCondition(expr), createMemberCondition(setExpr)));
		}

		SQLExpression condition = createInSetCondition(expr);

		if (setSymbol instanceof DataSymbol) {
			((DataSymbol) setSymbol).setPotentiallyNull(true);
		}
		_joinCollector.addLeftJoin(setJoin, condition);

		return createMemberCondition(setExpr);
	}

	/**
	 * Condition that the value of {@link InSet#getContext()} is one of the given values.
	 */
	private SQLExpression createInValues(InSet expr, SQLExpression values) {
		Expression testExpr = expr.getContext();
		SQLExpression test = inSet(evaluateValue(testExpr), values);
		if (_use == ConditionUse.REQUIRED) {
			return test;
		}

		/* For a null value, the result of the SQL test is neither true nor false. Therefore, its
		 * negation would not be fulfilled. */
		SQLExpression testedColumn;
		if (testExpr.getSymbol() instanceof ItemSymbol item) {
			testedColumn = item.createIdentifierExpr();
		} else {
			testedColumn = evaluateValue(testExpr);
		}
		return and(not(isNull(testedColumn)), test);
	}

	/**
	 * Condition that a row of the set represents the value of {@link InSet#getContext()}.
	 */
	private SQLExpression createInSetCondition(InSet expr) {
		SetExpression setExpr = expr.getSetExpr();
		SQLExpression condition;
		Expression testExpr = expr.getContext();
		Symbol contextSymbol = dataSymbol(testExpr);
		MetaObject testType = testExpr.getPolymorphicType();
		if (testType instanceof MOPrimitive) {
			condition = eq(evaluateValue(testExpr), setExpr.visitSetExpr(this, none));
		} else {
			condition = and(
				eq(
					testExpr.visit(_referenceAccess, ReferenceAspect.branch),
					setExpr.visitSetExpr(_referenceAccess, ReferenceAspect.branch)),
				eq(
					testExpr.visit(_referenceAccess, ReferenceAspect.name),
					setExpr.visitSetExpr(_referenceAccess, ReferenceAspect.name))
				);
		}
		
		return _joinBuilder.prependInSetLifeperiodJoinConditio(contextSymbol, setExpr.getSymbol(), condition);
	}

	/**
	 * The {@link Symbol} of the data the given expression is computed from.
	 */
	private static Symbol dataSymbol(Expression expr) {
		Symbol symbol = expr.getSymbol();
		if (symbol == null && expr instanceof UnaryOperation operation) {
			// E.g. the identifier of an object.
			return dataSymbol(operation.getExpr());
		}
		return symbol;
	}

	/**
	 * Condition that a row of the tables of the given set represents a member of the set.
	 */
	private SQLExpression createMemberCondition(SetExpression setExpr) {
		// Descend to set expression to build the WHERE part.
		SQLExpression innerWhere = setExpr.visitSetExpr(_whereBuilder, none);
		
		return and(innerWhere, not(setExpr.getSymbol().visit(_symbolMatcher, NullSymbol.INSTANCE)));
	}

	@Override
	public SQLExpression visitContext(ContextAccess expr, Void arg) {
		return expr.getSymbol().visit(EvalValue.INSTANCE, none);
	}

	@Override
	public SQLExpression visitHasType(HasType expr, Void arg) {
		return visitTypeCheck(expr);
	}

	@Override
	public SQLExpression visitInstanceOf(InstanceOf expr, Void arg) {
		return visitTypeCheck(expr);
	}

	private SQLExpression visitTypeCheck(TypeCheck expr) {
		ItemSymbol contextSym = (ItemSymbol) expr.getContext().getSymbol();
		SQLExpression test = SQLBoolean.FALSE;
		for (MetaObject type : expr.getConcreteTrueTypes()) {
			test = or(test, createTypeTest(contextSym, type));
		}
		if (test == SQLBoolean.TRUE) {
			// The type is statically known, but there may be no object.
			return not(contextSym.visit(_symbolMatcher, NullSymbol.INSTANCE));
		}
		return test;
	}

	private SQLExpression createTypeTest(ItemSymbol contextSym, MetaObject type) {
		return eq(contextSym.createTypeExpr(), literalString(type.getName()));
	}

	@Override
	public SQLExpression visitLiteral(Literal expr, Void arg) {
		Object value = expr.getValue();

		return literal(DBType.fromLiteralValue(value), value);
	}

	@Override
	public SQLExpression visitParameter(Parameter expr, Void arg) {
		DBType sqlType = primitiveSQLType(expr.getDeclaredType());
		return parameter(sqlType, expr.getName());
	}

	private DBType[] sqlType(MetaObject declaredType) {
		switch (declaredType.getKind()) {
			case item:
				return ReferenceSymbol.ITEM_TUPLE_DBTYPE;
			case primitive:
				return new DBType[] { primitiveSQLType(declaredType) };
			case tuple:
				List<MetaObject> entryTypes = ((MOTuple)declaredType).getEntryTypes();
				switch(entryTypes.size()) {
					case 0:
						return new DBType[0];
					case 1:
						return sqlType(entryTypes.get(0));
					default:
						DBType[][] types = new DBType[entryTypes.size()][0];
						int completeSize = 0;
						for (int i = 0; i < entryTypes.size(); i++) {
							types[i] = sqlType(entryTypes.get(i));
							completeSize += types[i].length;
						}
						DBType[] result = new DBType[completeSize];
						int destPos = 0;
						for (int i = 0; i < types.length; i++) {
							int length = types[i].length;
							System.arraycopy(types[i], 0, result, destPos, length);
							destPos += length;
						}
						return result;
				}
			case collection:
				return sqlType(((MOCollection) declaredType).getElementType());
			default:
				throw new UnsupportedOperationException();
		}
	}

	private DBType primitiveSQLType(MetaObject declaredType) {
		return ((MOPrimitive) declaredType).getDefaultSQLType();
	}

	private Conversion conversionForCollection(MetaObject declaredType) {
		Conversion conversion;
		if (declaredType.getKind() == Kind.item) {
			conversion = ITEM_TO_TUPLE_CONVERSION;
		} else {
			conversion = Conversion.IDENTITY;
		}
		return conversion;
	}

	@Override
	public SQLExpression visitMatches(Matches expr, Void arg) {
		// TODO bhu Automatically created
		throw new UnsupportedOperationException();
	}

	@Override
	public SQLExpression visitReference(Reference expr, Void arg) {
		ReferenceSymbol symbol = (ReferenceSymbol) expr.getSymbol();
		return _dereferencer.visitReferenceSymbol(symbol, none);
	}

	@Override
	public SQLExpression visitTuple(ExpressionTuple expr, Void arg) {
		// TODO bhu Automatically created
		throw new UnsupportedOperationException();
	}

	@Override
	public SQLExpression visitUnaryOperation(UnaryOperation expr, Void arg) {
		switch (expr.getOperator()) {
			case NOT:
				return not(evaluateTest(expr.getExpr(), _use.negate()));
			case IS_NULL:
				if (isCondition(expr.getExpr())) {
					// The result of a test is either true or false.
					return SQLBoolean.FALSE;
				}
				return isNull(evaluateValue(expr.getExpr()));
			case BRANCH:
				return ((DataSymbol) expr.getExpr().getSymbol()).createBranchExpr();
			case REVISION:
				return ((ItemSymbol) expr.getExpr().getSymbol()).createRevisionExpr();
			case HISTORY_CONTEXT:
				return ((ItemSymbol) expr.getExpr().getSymbol()).createHistoryContextExpr();
			case IDENTIFIER:
				return ((DataSymbol) expr.getExpr().getSymbol()).createIdentifierExpr();
			case TYPE_NAME:
				return ((DataSymbol) expr.getExpr().getSymbol()).createTypeExpr();
			default:
				throw new UnreachableAssertion("No such operator: " + expr.getOperator());
		}
	}

	@Override
	public SQLExpression visitIsCurrent(IsCurrent expr, Void arg) {
		SQLExpression contextRevision = ((ItemSymbol) expr.getContext().getSymbol()).createRevisionExpr();
		return eq(contextRevision, currentRevision());
	}

	@Override
	public SQLExpression visitRequestedHistoryContext(RequestedHistoryContext expr, Void arg) {
		return requestedHistoryContext();
	}

	@Override
	public SQLExpression visitNone(None expr, Void arg) {
		throw noEval();
	}

	@Override
	public SQLExpression visitSetLiteral(SetLiteral expr, Void arg) {
		Collection<? extends Object> values = expr.getValues();
		MetaObject polymorphicType = expr.getPolymorphicType();
		if (polymorphicType.getKind() == Kind.item) {
			return setLiteral(Mappings.map(ITEM_TO_TUPLE_MAPPING, values), ReferenceSymbol.ITEM_TUPLE_DBTYPE);
		} else {
			if (values.isEmpty()) {
				throw new IllegalArgumentException("Empty SetLiteral was removed before.");
			}
			DBType[] types;
			Object exampleValue = values.iterator().next();
			if (exampleValue instanceof Tuple) {
				Tuple exampleTuple = (Tuple) exampleValue;
				types = new DBType[exampleTuple.size()];
				for (int i = 0; i < types.length; i++) {
					types[i] = DBType.fromLiteralValue(exampleTuple.get(i));
				}
			} else {
				types = new DBType[] { DBType.fromLiteralValue(exampleValue) };
			}
			return setLiteral(values, types);
		}
	}

	@Override
	public SQLExpression visitSetParameter(SetParameter expr, Void arg) {
		MetaObject polymorphicType = expr.getPolymorphicType();
		Conversion conversion = conversionForCollection(polymorphicType);
		MetaObject declaredType = expr.getDeclaredType();
		return setParameter(conversion, expr.getName(), sqlType(declaredType));
	}

	@Override
	public SQLExpression visitAllOf(AllOf expr, Void arg) {
		throw noEval();
	}

	@Override
	public SQLExpression visitAnyOf(AnyOf expr, Void arg) {
		throw noEval();
	}

	@Override
	public SQLExpression visitSubstraction(Substraction expr, Void arg) {
		throw noEval();
	}

	@Override
	public SQLExpression visitIntersection(Intersection expr, Void arg) {
		throw noEval();
	}

	@Override
	public SQLExpression visitUnion(Union expr, Void arg) {
		throw noEval();
	}

	@Override
	public SQLExpression visitCrossProduct(CrossProduct expr, Void arg) {
		throw noEval();
	}

	@Override
	public SQLExpression visitFilter(Filter expr, Void arg) {
		throw noEval();
	}

	@Override
	public SQLExpression visitMapTo(MapTo expr, Void arg) {
		return evaluateValue(expr.getMapping());
	}

	private UnreachableAssertion noEval() {
		return new UnreachableAssertion("No evaluation possible.");
	}
}
