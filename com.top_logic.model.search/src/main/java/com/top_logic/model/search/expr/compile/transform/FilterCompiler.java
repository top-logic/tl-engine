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
import com.top_logic.basic.treexf.Match;
import com.top_logic.basic.treexf.Node;
import com.top_logic.basic.treexf.Transformation;
import com.top_logic.dob.MetaObject;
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
import com.top_logic.model.search.expr.compile.SearchExpressionCompiler;
import com.top_logic.model.search.expr.compile.eval.CompiledAnd;
import com.top_logic.model.search.expr.compile.eval.CompiledContext;
import com.top_logic.model.search.expr.compile.eval.ReadChecks;
import com.top_logic.model.search.expr.compile.eval.CompiledValue;
import com.top_logic.model.search.expr.compile.eval.InterpretedExpression;
import com.top_logic.model.search.expr.compile.eval.Value;
import com.top_logic.model.search.expr.compile.eval.Variable;
import com.top_logic.model.search.expr.interpreter.DefResolver;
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
 * A filter function {@code (b1 and b2) or b3} whose part {@code b2} cannot be compiled has no
 * compiled part, since an <code>or</code> is only compiled if both of its sides are. Its
 * distributed form {@code (b1 or b3) and (b2 or b3)} has the compiled part {@code b1 or b3}. The
 * distributed form evaluates {@code b2} where the original does not ({@code b1 == false},
 * {@code b3 == true}), which changes the result if {@code b2} reads a value the current user must
 * not read. The distributed form therefore only provides the database condition, and the original
 * filter function is evaluated on each database hit.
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
	 * If the filter function is not compiled completely, its form distributed with
	 * {@link Transformations#distributeOrAnd1()} is compiled as well. If the distributed form has a
	 * compiled part, it provides the database condition, and the original filter function is
	 * evaluated on each database hit ({@link Compilation#recheck()}). This is exact: for readable
	 * values, the distributed form has the same result as the original, so that the database
	 * delivers each object the original keeps; the evaluation in memory drops every other one.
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
		ReadChecks originalChecks = readChecks.get();
		Value original = new ExpressionCompiler(function.key(), tableType, concreteTypes, originalChecks)
			.compile(function.body());
		Compilation originalCompilation = new Compilation(original, originalChecks, false);
		if (!original.hasInterpretedPart()) {
			return originalCompilation;
		}

		Lambda distributed = distribute(function);
		if (distributed == null) {
			return originalCompilation;
		}
		ReadChecks distributedChecks = readChecks.get();
		Value distributedValue = new ExpressionCompiler(distributed.key(), tableType, concreteTypes, distributedChecks)
			.compile(distributed.body());
		if (!distributedValue.hasCompiledPart()) {
			return originalCompilation;
		}
		return new Compilation(distributedValue, distributedChecks, true);
	}

	/**
	 * The form of the given filter function distributed with
	 * {@link Transformations#distributeOrAnd1()}, or <code>null</code>, if the transformation does
	 * not apply.
	 *
	 * <p>
	 * A function with side effects is not distributed, since the distributed form evaluates some of
	 * its parts more than once.
	 * </p>
	 */
	private static Lambda distribute(Lambda function) {
		if (HasSideEffects.test(function)) {
			return null;
		}
		RecordingTransformation distributeOrAnd = new RecordingTransformation(Transformations.distributeOrAnd1());
		SearchExpression distributed = SearchExpressionCompiler.applyTransform(
			function, DefResolver.outerVariables(function),
			SearchExpressionCompiler.transformsWith(distributeOrAnd));
		return distributeOrAnd.applied() ? (Lambda) distributed : null;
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
	 * @param distributed
	 *        Whether the {@link #evaluator()} is compiled from the distributed form of the filter
	 *        function, see {@link FilterCompiler#compileFunction}.
	 */
	private static record Compilation(Value evaluator, ReadChecks readChecks, boolean distributed) {

		/**
		 * Whether the compiled part of the {@link #evaluator()} only pre-selects, so that the
		 * whole filter function must be evaluated on each database hit instead of the interpreted
		 * part of the {@link #evaluator()}.
		 *
		 * <p>
		 * This is the case, if the compiled part is compiled from the distributed form of the
		 * filter function, or if it contains an access with a read check, which the database does
		 * not apply (see {@link ReadChecks#compiledSecuredAccess()}).
		 * </p>
		 */
		boolean recheck() {
			return evaluator.hasCompiledPart() && (distributed || readChecks.compiledSecuredAccess());
		}
	}

	/**
	 * {@link Transformation} recording whether it was applied.
	 */
	private static class RecordingTransformation extends Transformation {

		private boolean _applied;

		RecordingTransformation(Transformation transformation) {
			super(transformation.getPattern(), transformation.getReplacement());
		}

		@Override
		public Node replace(Match match, Node node) {
			Node result = super.replace(match, node);
			if (result != node) {
				_applied = true;
			}
			return result;
		}

		/**
		 * Whether this transformation replaced a node.
		 */
		boolean applied() {
			return _applied;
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

		Value compile(SearchExpression expr) {
			switch (expr) {
				case And and:
					return compile(and.left()).processAnd(and, compile(and.right()));
				case Or or:
					return compile(or.left()).processOr(or, compile(or.right()));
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
