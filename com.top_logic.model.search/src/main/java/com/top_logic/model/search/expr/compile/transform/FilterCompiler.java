/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.compile.transform;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import com.top_logic.basic.UnreachableAssertion;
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
import com.top_logic.model.search.expr.Access;
import com.top_logic.model.search.expr.All;
import com.top_logic.model.search.expr.And;
import com.top_logic.model.search.expr.Call;
import com.top_logic.model.search.expr.CompareOp;
import com.top_logic.model.search.expr.Definition;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.Filter;
import com.top_logic.model.search.expr.Foreach;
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
import com.top_logic.model.search.expr.interpreter.Rewriter;
import com.top_logic.model.search.expr.interpreter.transform.Transformations;
import com.top_logic.model.search.expr.visit.Copy;
import com.top_logic.model.search.expr.visit.DefaultDescendingVisitor;

/**
 * {@link Rewriter} that (partially) compiles {@link Filter#getFunction()} and injects the compiled
 * part of the filter function into the {@link SetExpression} of {@link KBQuery} access expressions.
 * 
 * <p>
 * The system attempts to extract an {@link Expression} from the filter to be passed to the
 * database. Anything that cannot, in principle, be passed to the database is then evaluated on the
 * in-memory result.
 * </p>
 * 
 * <p>
 * If outer variables are accessed in the {@link Filter#getFunction() filter function}, a database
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
 * As pre-requisite, the {@link CreateTableAccess} transformation must be executed.
 * </p>
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class FilterCompiler extends Rewriter<Void> {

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
	 * @implNote The filters are compiled from the inside out, so that the filters of a chain
	 *           arrive at the {@link KBQuery} in the order in which they are applied.
	 */
	@Override
	public SearchExpression visitFilter(Filter expr, Void arg) {
		SearchExpression base = descendPart(expr, arg, expr.getBase());
		SearchExpression testFunction = descendPart(expr, arg, expr.getFunction());
		expr.setBase(base);
		expr.setFunction(testFunction);

		KBQuery query = baseQuery(base);
		if (query == null) {
			return compose(expr, arg);
		}
		MetaObject tableType = tableType(query);
		if (tableType == null) {
			return compose(expr, arg);
		}
		Object varName = testFunction.visit(FirstArg.INSTANCE, 0);
		if (varName == null) {
			throw new IllegalArgumentException("Invalid filter function, no free variable found: " + testFunction);
		}

		Compilation compilation = compileFunction(testFunction, varName, tableType, ReadChecks::withReadChecks);
		if (compilation.readChecks().prevented() || query.getUnrestricted() != null) {
			if (!(testFunction instanceof Lambda)) {
				// The filter is applied to the result of the query, whichever variant is executed.
				return compose(expr, arg);
			}
			return compileVariants(base, varName, tableType, compilation, testFunction);
		}

		Value evaluator = compilation.evaluator();
		if (evaluator.hasCompiledPart()) {
			CompiledValue compiled = evaluator.compiled();

			SearchExpression enhancedBase = base.visit(InjectCompiled.INSTANCE, compiled);
			if (compilation.recheck()) {
				// The database condition only pre-selects, see Compilation.recheck(). The whole
				// filter function decides on each database hit.
				return SearchExpressionFactory.filter(enhancedBase, testFunction);
			}
			if (evaluator.hasInterpretedPart()) {
				SearchExpression subExpression = evaluator.interpreted();
				return SearchExpressionFactory.filter(enhancedBase,
					SearchExpressionFactory.lambda(varName, subExpression));
			} else {
				return enhancedBase;
			}
		}
		return compose(expr, arg);
	}

	/**
	 * Compiles a filter whose result differs, if no read checks apply, into a {@link KBQuery} with
	 * an {@link KBQuery#getUnrestricted() unrestricted variant}.
	 *
	 * <p>
	 * The parts of the filter function that cannot be evaluated by the database become
	 * {@link KBQuery#getFilters() filters} of the respective variant, so that the choice of the
	 * variant decides about the whole filter. If the database condition of a variant only
	 * pre-selects, the whole filter function becomes its filter instead, see
	 * {@link Compilation#recheck()}.
	 * </p>
	 */
	private KBQuery compileVariants(SearchExpression base, Object varName, MetaObject tableType,
			Compilation compilation, SearchExpression testFunction) {
		KBQuery query = foldFilters(base);

		// The compilation reuses parts of the filter function in its result, the variant without
		// read checks must therefore be compiled from a copy.
		SearchExpression functionCopy = testFunction.visit(Copy.INSTANCE, null);
		Compilation unrestrictedCompilation =
			compileFunction(functionCopy, varName, tableType, ReadChecks::withoutReadChecks);

		KBQuery unrestricted = query.getUnrestricted();
		if (unrestricted == null) {
			unrestricted = (KBQuery) query.visit(Copy.INSTANCE, null);
		}
		KBQuery result = extend(query, varName, compilation, testFunction);
		result.setUnrestricted(extend(unrestricted, varName, unrestrictedCompilation, functionCopy));
		return result;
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
	 * @param varName
	 *        The name of the variable the filter function binds to the tested object.
	 * @param tableType
	 *        The table of the tested objects.
	 * @param readChecks
	 *        Creates the {@link ReadChecks} for a compilation.
	 */
	private static Compilation compileFunction(SearchExpression function, Object varName, MetaObject tableType,
			Supplier<ReadChecks> readChecks) {
		ReadChecks originalChecks = readChecks.get();
		Value original = function.visit(ExpressionCompiler.INSTANCE, new VarBinding(varName, tableType, originalChecks));
		Compilation originalCompilation = new Compilation(original, originalChecks, false);
		if (!original.hasInterpretedPart()) {
			return originalCompilation;
		}

		SearchExpression distributed = distribute(function);
		if (distributed == null) {
			return originalCompilation;
		}
		ReadChecks distributedChecks = readChecks.get();
		Value distributedValue =
			distributed.visit(ExpressionCompiler.INSTANCE, new VarBinding(varName, tableType, distributedChecks));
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
	private static SearchExpression distribute(SearchExpression function) {
		if (!(function instanceof Lambda)) {
			return null;
		}
		if (function.visit(HasSideEffects.INSTANCE, null).booleanValue()) {
			return null;
		}
		OuterDefinitions outer = new OuterDefinitions();
		function.visit(outer, null);

		RecordingTransformation distributeOrAnd = new RecordingTransformation(Transformations.distributeOrAnd1());
		SearchExpression distributed = SearchExpressionCompiler.applyTransform(
			function.visit(Copy.INSTANCE, null), outer.definitions(),
			SearchExpressionCompiler.transformsWith(distributeOrAnd));
		return distributeOrAnd.applied() ? distributed : null;
	}

	/**
	 * Moves the functions of the filters between the given expression and its {@link KBQuery} into
	 * the {@link KBQuery#getFilters() filters} of the query.
	 */
	private static KBQuery foldFilters(SearchExpression base) {
		if (base instanceof KBQuery query) {
			return query;
		}
		Filter filter = (Filter) base;
		KBQuery query = foldFilters(filter.getBase());
		query.setFilters(append(query.getFilters(), filter.getFunction()));
		KBQuery unrestricted = query.getUnrestricted();
		if (unrestricted != null) {
			unrestricted.setFilters(append(unrestricted.getFilters(), filter.getFunction().visit(Copy.INSTANCE, null)));
		}
		return query;
	}

	/**
	 * Adds the given (partially) compiled filter function to the given query.
	 *
	 * @param function
	 *        The filter function, evaluated on each database hit if the compiled part only
	 *        pre-selects, see {@link Compilation#recheck()}.
	 */
	private static KBQuery extend(KBQuery query, Object varName, Compilation compilation,
			SearchExpression function) {
		Value evaluator = compilation.evaluator();
		KBQuery result;
		if (evaluator.hasCompiledPart()) {
			result = (KBQuery) query.visit(InjectCompiled.INSTANCE, evaluator.compiled());
		} else {
			result = query;
		}
		if (compilation.recheck()) {
			result.setFilters(append(result.getFilters(), function));
		} else if (evaluator.hasInterpretedPart()) {
			result.setFilters(append(result.getFilters(),
				SearchExpressionFactory.lambda(varName, evaluator.interpreted())));
		}
		return result;
	}

	private static List<SearchExpression> append(List<SearchExpression> filters, SearchExpression filter) {
		List<SearchExpression> result = new ArrayList<>(filters);
		result.add(filter);
		return result;
	}

	/**
	 * The {@link KBQuery} the given expression filters, or <code>null</code>, if the given
	 * expression is no (filtered) database query.
	 */
	private static KBQuery baseQuery(SearchExpression base) {
		SearchExpression current = base;
		while (current instanceof Filter filter) {
			current = filter.getBase();
		}
		return current instanceof KBQuery query ? query : null;
	}

	private MetaObject tableType(KBQuery query) {
		String tableName = query.visit(GetTableType.INSTANCE, null);
		if (tableName == null) {
			return null;
		}
		try {
			return _typeContext.getType(tableName);
		} catch (UnknownTypeException ex) {
			throw new IllegalArgumentException("Unknown table type in: " + query, ex);
		}
	}

	private static class InjectCompiled extends Rewriter<CompiledValue> {

		/**
		 * Singleton {@link FilterCompiler.InjectCompiled} instance.
		 */
		public static final FilterCompiler.InjectCompiled INSTANCE = new FilterCompiler.InjectCompiled();

		private InjectCompiled() {
			// Singleton constructor.
		}

		@Override
		public SearchExpression visitFilter(Filter expr, CompiledValue arg) {
			// Only transform into base.
			return composeFilter(expr, arg, descendPart(expr, arg, expr.getBase()), expr.getFunction());
		}

		@Override
		public SearchExpression visitForeach(Foreach expr, CompiledValue arg) {
			throw new UnreachableAssertion("Foreach was not considered during filter optimization, see GetTableType.");
		}

		@Override
		public SearchExpression visitAll(All expr, CompiledValue arg) {
			throw new UnreachableAssertion("Meta-model access should have been eliminated before.");
		}

		@Override
		public SearchExpression visitKBQuery(KBQuery expr, CompiledValue arg) {
			List<CompiledValue> dynamicFilters = expr.getDynamicFilters();
			List<CompiledValue> extendedDynamicFilters = new ArrayList<>(dynamicFilters);
			Expression filter = buildFilter(ExpressionFactory.literal(Boolean.TRUE), extendedDynamicFilters, arg);

			SetExpression newQuery = ExpressionFactory.filter(expr.getQuery(), filter);
			List<CompiledValue> newDynamicFilters;
			if (dynamicFilters.size() == extendedDynamicFilters.size()) {
				newDynamicFilters = dynamicFilters;
			} else {
				newDynamicFilters = extendedDynamicFilters;
			}

			return SearchExpressionFactory.query(expr.getClassType(), newQuery, newDynamicFilters, expr.getFilters(),
				expr.getUnrestricted(), expr.usesSecurity());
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
		private Expression buildFilter(Expression filter, List<CompiledValue> dynamicalValues,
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
	}

	private static record VarBinding(Object varName, MetaObject tableType, ReadChecks readChecks) {
		// nothing special here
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
	 * Collects the {@link Definition}s of the variables, the visited expression uses without
	 * binding them itself.
	 */
	private static class OuterDefinitions extends DefResolver {

		private final Map<Object, Definition> _definitions = new HashMap<>();

		@Override
		protected Definition resolveUnbound(Var expr) {
			Definition definition = expr.getDef();
			if (definition == null) {
				return super.resolveUnbound(expr);
			}
			_definitions.put(expr.getName(), definition);
			return definition;
		}

		/**
		 * The {@link Definition}s of the variables used without binding, indexed by variable name.
		 */
		Map<Object, Definition> definitions() {
			return _definitions;
		}
	}

	private static class ExpressionCompiler extends DefaultDescendingVisitor<Value, VarBinding> {

		/**
		 * Singleton {@link FilterCompiler.ExpressionCompiler} instance.
		 */
		public static final FilterCompiler.ExpressionCompiler INSTANCE = new FilterCompiler.ExpressionCompiler();

		private ExpressionCompiler() {
			// Singleton constructor.
		}

		@Override
		protected Value composeAnd(And expr, VarBinding arg, Value leftResult, Value rightResult) {
			return leftResult.processAnd(expr, rightResult);
		}

		@Override
		protected Value composeOr(Or expr, VarBinding arg, Value leftResult, Value rightResult) {
			return leftResult.processOr(expr, rightResult);
		}

		@Override
		protected Value composeNot(Not expr, VarBinding arg, Value argumentResult) {
			return argumentResult.processNot(expr);
		}

		@Override
		protected Value composeEquals(IsEqual expr, VarBinding arg, Value leftResult, Value rightResult) {
			return leftResult.processEquals(expr, rightResult);
		}

		@Override
		protected Value composeCompareOp(CompareOp expr, VarBinding arg, Value leftResult, Value rightResult) {
			return leftResult.processCompareOp(expr, rightResult);
		}

		@Override
		protected Value composeAccess(Access expr, VarBinding arg, Value selfResult) {
			return selfResult.processAccess(expr, expr.getPart(), arg.readChecks());
		}

		@Override
		public Value visitLambda(Lambda expr, VarBinding arg) {
			if (arg.varName().equals(expr.getName())) {
				// Reduce the filter function to its body. The function is re-assembled afterwards.
				return expr.getBody().visit(this, arg);
			}
			return super.visitLambda(expr, arg);
		}

		@Override
		public Value visitLiteral(Literal expr, VarBinding arg) {
			return Value.literal(expr, expr.getValue());
		}

		@Override
		public Value visitVar(Var expr, VarBinding arg) {
			if (expr.getName().equals(arg.varName())) {
				return new CompiledContext(arg.tableType());
			}
			return new Variable(expr.getKey());
		}

		@Override
		protected Value compose(SearchExpression expr, VarBinding arg, Value result) {
			// By default, treat all expressions as interpreted.
			return new InterpretedExpression(expr);
		}

	}

	/**
	 * Finds the {@link Var#getName() name} of the variable, the first argument of the visited
	 * {@link SearchExpression} is bound to, or <code>null</code> if the visited expression does no
	 * variable binding.
	 */
	private static class FirstArg extends DefaultDescendingVisitor<Object, Integer> {
		/**
		 * Singleton {@link FilterCompiler.FirstArg} instance.
		 */
		public static final FilterCompiler.FirstArg INSTANCE = new FilterCompiler.FirstArg();

		private FirstArg() {
			// Singleton constructor.
		}

		@Override
		public Object visitLambda(Lambda expr, Integer bindings) {
			if (bindings > 0) {
				return expr.getBody().visit(this, bindings - 1);
			} else {
				return expr.getName();
			}
		}

		@Override
		public Object visitCall(Call expr, Integer bindings) {
			return expr.getFunction().visit(this, bindings + 1);
		}
	}

	static class GetTableType extends DefaultDescendingVisitor<String, Void> {

		public static final GetTableType INSTANCE = new GetTableType();

		private GetTableType() {
			// Singleton constructor.
		}

		@Override
		public String visitKBQuery(KBQuery expr, Void arg) {
			return expr.getQuery().visitQuery(QueryType.INSTANCE, arg);
		}

		@Override
		protected String descendPart(SearchExpression expr, Void arg, SearchExpression part) {
			// Do never descend into the self-part of any other expression than the ones listed
			// here.
			return null;
		}

		@Override
		public String visitFilter(Filter expr, Void arg) {
			return expr.getBase().visit(this, arg);
		}

		/**
		 * Retrieves the unique table name that is accessed by a certain {@link SetExpression}, or
		 * <code>null</code> if unknown or not unique.
		 */
		static class QueryType extends DefaultDescendingQueryVisitor<String, String, String, String, String, Void> {

			@SuppressWarnings("hiding")
			public static final GetTableType.QueryType INSTANCE = new GetTableType.QueryType();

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

}
