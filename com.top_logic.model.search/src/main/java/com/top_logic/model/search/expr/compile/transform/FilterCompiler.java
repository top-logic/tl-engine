/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.compile.transform;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import com.top_logic.basic.NamedConstant;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.attr.MOPrimitive;
import com.top_logic.dob.ex.UnknownTypeException;
import com.top_logic.dob.meta.TypeContext;
import com.top_logic.knowledge.search.AllOf;
import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.search.ExpressionFactory;
import com.top_logic.knowledge.search.Parameter;
import com.top_logic.knowledge.search.SetExpression;
import com.top_logic.knowledge.service.db2.expr.visit.DefaultDescendingQueryVisitor;
import com.top_logic.model.TLClass;
import com.top_logic.model.search.expr.Access;
import com.top_logic.model.search.expr.And;
import com.top_logic.model.search.expr.CompareOp;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.Filter;
import com.top_logic.model.search.expr.IsEqual;
import com.top_logic.model.search.expr.KBQuery;
import com.top_logic.model.search.expr.Lambda;
import com.top_logic.model.search.expr.Literal;
import com.top_logic.model.search.expr.Not;
import com.top_logic.model.search.expr.Or;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.SearchExpressionFactory;
import com.top_logic.model.search.expr.Var;
import com.top_logic.model.search.expr.compile.eval.CompiledAnd;
import com.top_logic.model.search.expr.compile.eval.CompiledContext;
import com.top_logic.model.search.expr.compile.eval.ReadChecks;
import com.top_logic.model.search.expr.compile.eval.CompiledValue;
import com.top_logic.model.search.expr.compile.eval.InterpretedExpression;
import com.top_logic.model.search.expr.compile.eval.Value;
import com.top_logic.model.search.expr.compile.eval.Variable;
import com.top_logic.model.search.expr.interpreter.transform.Transformations;

/**
 * Processing that (partially) compiles {@link Filter#function()} and injects the compiled part of
 * the filter function into the {@link SetExpression} of {@link KBQuery} access expressions.
 * 
 * <p>
 * The system attempts to extract an {@link Expression} from the filter to be passed to the
 * database. Anything that cannot, in principle, be passed to the database is then evaluated on the
 * in-memory result.
 * </p>
 * 
 * <p>
 * If outer variables are accessed in the {@link Filter#function() filter function}, a database
 * filter expression cannot be created at compile time, because the values for these arguments are
 * required ({@link Parameter} cannot be used because an argument could be null; see #9479). In this
 * case, the creation of the {@link Expression} is deferred to evaluation time.
 * </p>
 * 
 * <p>
 * The database applies no read checks. If the compiled part contains an attribute access with a
 * read check, the database condition only pre-selects, and the whole filter function is evaluated
 * on each database hit once more, see {@link ReadChecks#compiledSecuredAccess()}.
 * </p>
 *
 * <p>
 * For a filter function {@code (b1 and b2) or b3} whose part {@code b2} cannot be compiled, the
 * database condition {@code b1 or b3} pre-selects the objects, and the whole <code>or</code> is
 * evaluated on each database hit.
 * </p>
 *
 * <p>
 * Only a {@link Lambda} written in place can be compiled. Any other expression, e.g. a {@link Var}
 * holding a function, delivers the function at evaluation time. Such a {@link Filter} is applied in
 * memory to the result of the query.
 * </p>
 *
 * <p>
 * As pre-requisite, the {@link CreateTableAccess} transformation must be executed.
 * </p>
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class FilterCompiler {

	private final TypeContext _typeContext;

	/**
	 * Creates a {@link FilterCompiler}.
	 *
	 * @param typeContext
	 *        The table types.
	 */
	public FilterCompiler(TypeContext typeContext) {
		_typeContext = typeContext;
	}

	/**
	 * Compiles all filters in the given expression.
	 * 
	 * @implNote The filters are compiled from the inside out, so that the filters of a chain
	 *           arrive at the {@link KBQuery} in the order in which they are applied.
	 */
	public SearchExpression compile(SearchExpression expr) {
		SearchExpression result = expr.mapParts(this::compile);
		return result instanceof Filter filter ? compileFilter(filter) : result;
	}

	private SearchExpression compileFilter(Filter expr) {
		SearchExpression base = expr.base();
		if (!(expr.function() instanceof Lambda function)) {
			// Which function is applied, is not known before the evaluation.
			return expr;
		}
		KBQuery query = baseQuery(base);
		if (query == null) {
			return expr;
		}
		MetaObject tableType = tableType(query);
		if (tableType == null) {
			return expr;
		}
		Set<TLClass> concreteTypes = query.instances().types();

		Compilation compilation = compileFunction(function, tableType, concreteTypes, ReadChecks::withReadChecks);
		if (compilation.readChecks().prevented() || compilation.readChecks().compiledSecuredAccess()
			|| query.unrestricted() != null) {
			return compileVariants(base, tableType, concreteTypes, compilation, function);
		}

		Value evaluator = compilation.evaluator();
		if (!evaluator.hasCompiledPart()) {
			return expr;
		}
		SearchExpression enhancedBase = injectCompiled(base, evaluator.compiled());
		if (compilation.recheck()) {
			// The database condition only pre-selects, see Compilation.recheck(). The whole
			// filter function decides on each database hit.
			return SearchExpressionFactory.filter(enhancedBase, function);
		}
		if (evaluator.hasInterpretedPart()) {
			return SearchExpressionFactory.filter(enhancedBase, function.withBody(evaluator.interpreted()));
		}
		return enhancedBase;
	}

	/**
	 * Compiles a filter with read checks into a {@link KBQuery} with an
	 * {@link KBQuery#unrestricted() unrestricted variant}.
	 *
	 * <p>
	 * The parts of the filter function that cannot be evaluated by the database become
	 * {@link KBQuery#filters() filters} of the respective variant, so that the choice of the
	 * variant decides about the whole filter. If the database condition of a variant only
	 * pre-selects, the whole filter function becomes its filter instead, see
	 * {@link Compilation#recheck()}.
	 * </p>
	 */
	private static KBQuery compileVariants(SearchExpression base, MetaObject tableType, Set<TLClass> concreteTypes,
			Compilation compilation, Lambda function) {
		KBQuery query = foldFilters(base);
		Compilation unrestrictedCompilation =
			compileFunction(function, tableType, concreteTypes, ReadChecks::withoutReadChecks);

		KBQuery unrestricted = query.unrestricted() == null ? query : query.unrestricted();
		return extend(query, compilation, function)
			.withUnrestricted(extend(unrestricted, unrestrictedCompilation, function));
	}

	/**
	 * Compiles the given filter function.
	 *
	 * <p>
	 * If the filter function is not compiled completely, it is {@link Transformations#simplifyPredicate(Lambda)
	 * simplified}
	 * before: a part that can be compiled is not found below a negation. The simplified function
	 * makes the same decision.
	 * </p>
	 *
	 * @param function
	 *        The filter function.
	 * @param tableType
	 *        The table of the tested objects.
	 * @param concreteTypes
	 *        The concrete types of the tested objects.
	 * @param readChecks
	 *        Creates the {@link ReadChecks} for a compilation.
	 */
	private static Compilation compileFunction(Lambda function, MetaObject tableType, Set<TLClass> concreteTypes,
			Supplier<ReadChecks> readChecks) {
		Compilation compilation = compileBody(function, tableType, concreteTypes, readChecks.get());
		if (!compilation.evaluator().hasInterpretedPart() || HasSideEffects.test(function)) {
			return compilation;
		}
		// Changes nothing, if the function is part of an expression without side effects.
		Lambda simplified = Transformations.simplifyPredicate(function);
		return simplified == function ? compilation
			: compileBody(simplified, tableType, concreteTypes, readChecks.get());
	}

	private static Compilation compileBody(Lambda function, MetaObject tableType, Set<TLClass> concreteTypes,
			ReadChecks readChecks) {
		Value evaluator = new ExpressionCompiler(function.key(), tableType, concreteTypes, readChecks)
			.compileCondition(function.body());
		return new Compilation(evaluator, readChecks);
	}

	/**
	 * Moves the functions of the filters between the given expression and its {@link KBQuery} into
	 * the {@link KBQuery#filters() filters} of the query.
	 */
	private static KBQuery foldFilters(SearchExpression base) {
		if (base instanceof KBQuery query) {
			return query;
		}
		Filter filter = (Filter) base;
		KBQuery query = foldFilters(filter.base());
		KBQuery result = query.withFilter(filter.function());
		KBQuery unrestricted = query.unrestricted();
		return unrestricted == null ? result : result.withUnrestricted(unrestricted.withFilter(filter.function()));
	}

	/**
	 * Adds the given (partially) compiled filter function to the given query.
	 *
	 * @param function
	 *        The filter function, evaluated on each database hit if the compiled part only
	 *        pre-selects, see {@link Compilation#recheck()}.
	 */
	private static KBQuery extend(KBQuery query, Compilation compilation, Lambda function) {
		Value evaluator = compilation.evaluator();
		KBQuery result = evaluator.hasCompiledPart() ? injectCompiled(query, evaluator.compiled()) : query;
		if (compilation.recheck()) {
			return result.withFilter(function);
		}
		if (evaluator.hasInterpretedPart()) {
			return result.withFilter(function.withBody(evaluator.interpreted()));
		}
		return result;
	}

	/**
	 * The {@link KBQuery} the given expression filters, or <code>null</code>, if the given
	 * expression is no (filtered) database query.
	 */
	private static KBQuery baseQuery(SearchExpression base) {
		SearchExpression current = base;
		while (current instanceof Filter filter) {
			current = filter.base();
		}
		return current instanceof KBQuery query ? query : null;
	}

	private MetaObject tableType(KBQuery query) {
		String tableName = query.query().visitQuery(QueryType.INSTANCE, null);
		if (tableName == null) {
			return null;
		}
		try {
			return _typeContext.getType(tableName);
		} catch (UnknownTypeException ex) {
			throw new IllegalArgumentException("Unknown table type in: " + query, ex);
		}
	}

	/**
	 * Adds the given condition to the {@link #baseQuery(SearchExpression) query} below the given
	 * expression.
	 */
	private static SearchExpression injectCompiled(SearchExpression base, CompiledValue condition) {
		if (base instanceof Filter(var innerBase, var function)) {
			return SearchExpressionFactory.filter(injectCompiled(innerBase, condition), function);
		}
		return injectCompiled((KBQuery) base, condition);
	}

	private static KBQuery injectCompiled(KBQuery query, CompiledValue condition) {
		List<CompiledValue> dynamicFilters = new ArrayList<>(query.dynamicFilters());
		Expression filter = buildFilter(ExpressionFactory.literal(Boolean.TRUE), dynamicFilters, condition);

		List<CompiledValue> conditions = new ArrayList<>(query.conditions());
		conditions.add(condition);

		return SearchExpressionFactory.query(query.instances(), ExpressionFactory.filter(query.query(), filter),
			conditions, dynamicFilters, query.filters(), query.unrestricted(), query.usesSecurity());
	}

	/**
	 * Analyzes the given CompiledValue and extends the given filter expression as much as
	 * possible at compile time.
	 * 
	 * <p>
	 * To do this, top-level {@link CompiledAnd ANDs} are broken down into their individual
	 * parts and handled separately.
	 * </p>
	 * 
	 * <p>
	 * If a {@link CompiledValue} requires the {@link EvalContext evaluation context} and
	 * therefore a filter expression cannot be created, the {@link CompiledValue} is added to
	 * the <code>dynamicValues</code>.
	 */
	private static Expression buildFilter(Expression filter, List<CompiledValue> dynamicalValues,
			CompiledValue value) {
		if (value instanceof CompiledAnd and) {
			filter = buildFilter(filter, dynamicalValues, and.left());
			filter = buildFilter(filter, dynamicalValues, and.right());
		} else {
			if (value.needsEvalContext()) {
				dynamicalValues.add(value);
			} else {
				try {
					filter = ExpressionFactory.and(filter, value.buildExpression(null));
				} catch (CompiledValue.IncompatibleTypes ex) {
					/* This case must not happen because the CompiledValue does not access the
					 * context. */
					dynamicalValues.add(value);
				}
			}
		}
		return filter;
	}

	/**
	 * The compilation of a filter function.
	 *
	 * @param evaluator
	 *        The compiled filter function with its compiled and its interpreted part.
	 * @param readChecks
	 *        The {@link ReadChecks} observed during the compilation.
	 */
	private static record Compilation(Value evaluator, ReadChecks readChecks) {

		/**
		 * Whether the compiled part of the {@link #evaluator()} only pre-selects, so that the
		 * whole filter function must be evaluated on each database hit instead of the interpreted
		 * part of the {@link #evaluator()}.
		 *
		 * <p>
		 * This is the case, if it contains an access with a read check, which the database does not
		 * apply (see {@link ReadChecks#compiledSecuredAccess()}).
		 * </p>
		 */
		boolean recheck() {
			return evaluator.hasCompiledPart() && readChecks.compiledSecuredAccess();
		}
	}

	/**
	 * Separates the body of a filter function into the part the database can evaluate and the rest.
	 *
	 * @param testedObject
	 *        The {@link Lambda#key() key} of the variable the filter function binds to the tested object.
	 * @param tableType
	 *        The table of the tested objects.
	 * @param concreteTypes
	 *        The concrete types of the tested objects.
	 * @param readChecks
	 *        Observes the accesses with read checks.
	 */
	private record ExpressionCompiler(NamedConstant testedObject, MetaObject tableType, Set<TLClass> concreteTypes,
			ReadChecks readChecks) {

		/**
		 * Compiles an expression that is used as condition. A value that is no boolean, e.g. a text, is no
		 * condition for the database, but may be {@link SearchExpression#isTrue(Object) equivalent to
		 * true}.
		 */
		Value compileCondition(SearchExpression expr) {
			Value value = compile(expr);
			if (value.hasCompiledPart() && !value.compiled().notifyExpectedCompiledType(MOPrimitive.BOOLEAN)) {
				return new InterpretedExpression(expr);
			}
			return value;
		}

		private Value compile(SearchExpression expr) {
			switch (expr) {
				case And and:
					return compileCondition(and.left()).processAnd(and, compileCondition(and.right()));
				case Or or:
					return compileCondition(or.left()).processOr(or, compileCondition(or.right()));
				case Not not:
					return compile(not.argument()).processNot(not);
				case IsEqual isEqual:
					return compile(isEqual.left()).processEquals(isEqual, compile(isEqual.right()));
				case CompareOp compare:
					return compile(compare.left()).processCompareOp(compare, compile(compare.right()));
				case Access access:
					return compile(access.self()).processAccess(access, access.part(), readChecks);
				case Literal literal:
					return Value.literal(literal, literal.value());
				case Var variable:
					return variable.key() == testedObject ? new CompiledContext(tableType, concreteTypes)
						: new Variable(variable.key());
				default:
					// The accesses below decide, whether the read checks matter.
					expr.parts().forEach(this::compile);

					// By default, treat all expressions as interpreted.
					return new InterpretedExpression(expr);
			}
		}

	}

	/**
	 * Retrieves the unique table name that is accessed by a certain {@link SetExpression}, or
	 * <code>null</code> if unknown or not unique.
	 */
	private static class QueryType extends DefaultDescendingQueryVisitor<String, String, String, String, Void> {

		public static final QueryType INSTANCE = new QueryType();

		private QueryType() {
			// Singleton constructor.
		}

		@Override
		public String visitAllOf(AllOf expr, Void arg) {
			return expr.getTypeName();
		}

		@Override
		public String visitFilter(com.top_logic.knowledge.search.Filter expr, Void arg) {
			return expr.getSource().visitQuery(this, arg);
		}
	}

}
