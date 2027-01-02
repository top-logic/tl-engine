/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;

import com.top_logic.basic.UnreachableAssertion;
import com.top_logic.basic.col.CloseableIterator;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.knowledge.search.BranchParam;
import com.top_logic.knowledge.search.Expression;
import com.top_logic.knowledge.search.ExpressionFactory;
import com.top_logic.knowledge.search.Order;
import com.top_logic.knowledge.search.OrderSpec;
import com.top_logic.knowledge.search.RangeParam;
import com.top_logic.knowledge.search.RevisionQuery;
import com.top_logic.knowledge.search.SetExpression;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.db2.DBKnowledgeBase;
import com.top_logic.knowledge.service.db2.NumberSummary;
import com.top_logic.knowledge.service.db2.ResultGroup;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.WithSecurityCheck;
import com.top_logic.model.search.expr.compile.eval.CompiledAttributeAccess;
import com.top_logic.model.search.expr.compile.eval.CompiledCompareOp;
import com.top_logic.model.search.expr.compile.eval.CompiledContext;
import com.top_logic.model.search.expr.compile.eval.CompiledValue;
import com.top_logic.model.search.expr.compile.eval.QueryRights;
import com.top_logic.model.search.expr.compile.eval.ReadChecks;
import com.top_logic.model.search.expr.compile.eval.Value;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.ToString;
import com.top_logic.model.security.AccessScope;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.security.ReferenceContext;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.util.TLContext;

/**
 * Execution of a pre-compiled knowledge base query.
 * 
 * <p>
 * {@link KBQuery} expressions are created internally during the query optimization process.
 * </p>
 *
 * <p>
 * The parts of filter functions that cannot be evaluated by the database are kept as
 * {@link #filters() filters} that are applied to the result of the database query.
 * </p>
 *
 * <p>
 * Whether an attribute access can be evaluated by the database may depend on the read checks of
 * the interpreted evaluation. If a read check prevents the compilation of an access, the query
 * carries an {@link #unrestricted() unrestricted variant} that is compiled without read checks.
 * The variant is executed where no read can be denied: without security, in a context with
 * {@link ThreadContext#isAdmin() administrative rights}, and if the user has the same rights on all
 * hits, see {@link #getExecution(EvalContext)}.
 * </p>
 * 
 * @param instances
 *        The instances the {@link #query() query} selects from.
 * @param query
 *        The internal query.
 * @param conditions
 *        All conditions of the filters the database evaluates. An object must fulfill each of them.
 *
 *        <p>
 *        The conditions are part of the {@link #query() query}, except for the
 *        {@link #dynamicFilters() dynamic} ones, which are added at evaluation time.
 *        </p>
 * @param dynamicFilters
 *        List of {@link CompiledValue}s that dynamically creates a filter {@link Expression} at
 *        evaluation time based on the given arguments.
 * @param filters
 *        Filter functions that are applied in the given order to the result of the database query.
 *
 *        <p>
 *        These are the parts of the compiled filter functions that cannot be evaluated by the
 *        database. Each function takes a result object and decides whether it is kept.
 *        </p>
 * @param unrestricted
 *        The variant of this query compiled without read checks, or <code>null</code>, if it would not
 *        differ from this query.
 *
 *        <p>
 *        The variant is executed instead of this query, if this query does not
 *        {@link #usesSecurity() use security}, if the current context has
 *        {@link ThreadContext#isAdmin() administrative rights}, or if the current user has the same rights
 *        on all hits ({@link Execution#DATABASE}). In these cases, no read can be denied, so that attribute
 *        accesses can be evaluated by the database without bypassing a read check.
 *        </p>
 * @param usesSecurity
 *        See {@link #usesSecurity()}.
 *
 * @see SearchExpressionFactory#query(TableInstances, SetExpression, List, List, List, KBQuery, boolean)
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public record KBQuery(TableInstances instances, SetExpression query, List<CompiledValue> conditions,
		List<CompiledValue> dynamicFilters, List<SearchExpression> filters, KBQuery unrestricted, boolean usesSecurity)
		implements SearchExpression, WithSecurityCheck {

	/**
	 * Creates a {@link KBQuery}.
	 */
	public KBQuery {
		conditions = List.copyOf(conditions);
		dynamicFilters = List.copyOf(dynamicFilters);
		filters = List.copyOf(filters);
	}

	/**
	 * How a {@link KBQuery} is executed for a user.
	 */
	public enum Execution {

		/**
		 * The database decides alone: the user may see each hit, and everything the filters read.
		 */
		DATABASE,

		/**
		 * Nothing is queried: the user may see no object of the queried types.
		 */
		NONE,

		/**
		 * The rights, and the filters the database cannot evaluate, are checked in memory for each hit of the
		 * database.
		 */
		MEMORY;

	}

	/**
	 * Decision about an execution.
	 *
	 * @param kind
	 *        How to execute the query.
	 * @param types
	 *        The concrete types to query. Types the user cannot see are left out.
	 * @param query
	 *        The complete query for {@link Execution#DATABASE}, otherwise <code>null</code>.
	 * @param rights
	 *        The rights of the user on all hits for {@link Execution#DATABASE}, <code>null</code>, if the
	 *        query does not check rights.
	 */
	private record Plan(Execution kind, Set<TLClass> types, SetExpression query, QueryRights rights) {

		/** A plan other than {@link Execution#DATABASE}. */
		Plan(Execution kind, Set<TLClass> types) {
			this(kind, types, null, null);
		}
	}

	/**
	 * The {@link TLClass} type all results are compatible with.
	 */
	public TLClass getClassType() {
		return instances().classType();
	}

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		return execute(definitions, ExpressionFactory.NO_ORDER,
			plan -> load(definitions, plan.query(), Collections.emptyList(), ExpressionFactory.NO_ORDER),
			Function.identity());
	}

	/**
	 * Objects of the result, among which are those that are first, when the result is sorted.
	 *
	 * <p>
	 * If the {@link #getExecution(EvalContext) database decides alone} about the result, and it knows the
	 * values to sort by, it only delivers the requested number. Otherwise, the complete result is
	 * delivered. In both cases, objects with the same value are in the order of their identifiers, so that
	 * the first objects are the same for all users that see the same objects.
	 * </p>
	 *
	 * @param count
	 *        The number of objects requested, at least one.
	 * @param key
	 *        The attribute to sort by.
	 */
	List<TLObject> first(int count, SortKey key, EvalContext definitions) {
		return execute(definitions, identifierOrder(), plan -> {
			OrderSpec order = orderBy(key, plan, definitions);
			if (order == null) {
				return load(definitions, plan.query(), Collections.emptyList(), identifierOrder());
			}
			RevisionQuery<TLObject> query =
				ExpressionFactory.queryResolved(BranchParam.single, RangeParam.head,
					ExpressionFactory.NO_QUERY_PARAMETERS, plan.query(),
					ExpressionFactory.orders(new ArrayList<>(List.of(order, identifierOrder()))), TLObject.class);
			return definitions.getKnowledgeBase().search(query, ExpressionFactory.revisionArgs().setStopRow(count));
		}, Function.identity());
	}

	/**
	 * The complete result in the order of the identifiers.
	 *
	 * @see #first(int, SortKey, EvalContext)
	 */
	List<TLObject> byIdentifier(EvalContext definitions) {
		return execute(definitions, identifierOrder(),
			plan -> load(definitions, plan.query(), Collections.emptyList(), identifierOrder()), Function.identity());
	}

	private static OrderSpec identifierOrder() {
		return ExpressionFactory.order(ExpressionFactory.identifier());
	}

	/**
	 * The given order for the database, <code>null</code>, if the hits must be sorted in memory.
	 *
	 * @param plan
	 *        The plan of an execution in the {@link Execution#DATABASE}.
	 */
	private OrderSpec orderBy(SortKey key, Plan plan, EvalContext definitions) {
		CompiledAttributeAccess column = column(key.access(), plan, definitions);
		if (column == null || !CompiledCompareOp.supportsCompiledCompare(column.compiledType())) {
			return null;
		}
		try {
			return ExpressionFactory.order(column.buildExpression(definitions), key.descending(), key.nullOrder());
		} catch (CompiledValue.IncompatibleTypes ex) {
			return null;
		}
	}

	/**
	 * The column with the values of the given attribute of the hits, <code>null</code>, if the database
	 * does not know the values, or the user may not read each of them.
	 *
	 * <p>
	 * If the attribute is a reference, the user may see its value, but not necessarily the referenced
	 * object.
	 * </p>
	 *
	 * @param plan
	 *        The plan of an execution in the {@link Execution#DATABASE}.
	 */
	private CompiledAttributeAccess column(Access access, Plan plan, EvalContext definitions) {
		if (hasUncommittedChanges(definitions.getKnowledgeBase())) {
			return null;
		}
		if (plan.rights() == null && access.usesSecurity() && !ThreadContext.isAdmin()) {
			// The rights on the values are not known.
			return null;
		}
		Value value = new CompiledContext(instances().table(), plan.types()).processAccess(access, access.part(),
			ReadChecks.withoutReadChecks());
		if (!(value instanceof CompiledAttributeAccess column)
			|| plan.rights() != null && !column.isAttributeReadable(plan.rights(), definitions)) {
			return null;
		}
		return column;
	}

	/**
	 * Lets the database summarize the numbers in an attribute of the result.
	 *
	 * @param sum
	 *        Whether the {@link NumberSummary#sum() sum} is required.
	 * @return <code>null</code>, if the values must be summarized in memory. Nothing has been loaded in
	 *         this case.
	 */
	NumberSummary summarize(Access attribute, boolean sum, EvalContext definitions) {
		KBQuery executed = executed();
		Plan plan = executed.plan(definitions);
		if (plan.kind() == Execution.NONE) {
			return NumberSummary.EMPTY;
		}
		if (plan.kind() != Execution.DATABASE
			|| !(definitions.getKnowledgeBase() instanceof DBKnowledgeBase kb)) {
			return null;
		}
		CompiledAttributeAccess column = executed.column(attribute, plan, definitions);
		if (column == null || !(column.isInteger() || !sum && column.isDouble())) {
			return null;
		}
		try {
			return kb.summarize(ExpressionFactory.queryResolved(plan.query(),
				ExpressionFactory.order(column.buildExpression(definitions)), TLObject.class)).orElse(null);
		} catch (CompiledValue.IncompatibleTypes ex) {
			return null;
		}
	}

	/**
	 * Splits the result into groups of objects with the same value of an attribute.
	 *
	 * <p>
	 * The groups are in the order of the identifiers of their first objects. There may be several groups
	 * with the same value: if the {@link #getExecution(EvalContext) database does not decide alone} about
	 * the result, or it cannot compare the values, each object is a group of its own.
	 * </p>
	 */
	List<ResultGroup<TLObject>> group(Access attribute, EvalContext definitions) {
		Function<List<TLObject>, List<ResultGroup<TLObject>>> inMemory = result -> {
			definitions.checkResult(result);
			return result.stream().map(object -> new ResultGroup<>(object, 1)).toList();
		};
		return execute(definitions, identifierOrder(), plan -> {
			CompiledAttributeAccess column = column(attribute, plan, definitions);
			if (column != null && column.isGroupable()
				&& definitions.getKnowledgeBase() instanceof DBKnowledgeBase kb) {
				Optional<List<ResultGroup<TLObject>>> groups = kb.group(ExpressionFactory
					.queryResolved(plan.query(), ExpressionFactory.order(column.buildGroupKey()), TLObject.class));
				if (groups.isPresent()) {
					return groups.get();
				}
			}
			return inMemory.apply(load(definitions, plan.query(), Collections.emptyList(), identifierOrder()));
		}, inMemory);
	}

	/**
	 * The number of objects the evaluation of this query delivers.
	 *
	 * <p>
	 * If the {@link #getExecution(EvalContext) database decides alone} about the result, it only counts
	 * the hits. Otherwise, the result is computed and counted in memory.
	 * </p>
	 */
	long count(EvalContext definitions) {
		Function<List<TLObject>, Long> inMemory = result -> {
			definitions.checkResult(result);
			return Long.valueOf(result.size());
		};
		return execute(definitions, ExpressionFactory.NO_ORDER, plan -> {
			KnowledgeBase kb = definitions.getKnowledgeBase();
			if (hasUncommittedChanges(kb)) {
				return inMemory.apply(
					load(definitions, plan.query(), Collections.emptyList(), ExpressionFactory.NO_ORDER));
			}
			return Long.valueOf(kb.compileQuery(ExpressionFactory.queryResolved(plan.query(), TLObject.class)).count());
		}, inMemory).longValue();
	}

	private static boolean hasUncommittedChanges(KnowledgeBase kb) {
		return kb instanceof DBKnowledgeBase dbKB && dbKB.hasUncommittedChanges();
	}

	/**
	 * Executes this query.
	 *
	 * @param order
	 *        The order in which the hits are loaded, if the database cannot decide alone.
	 * @param inDatabase
	 *        Computes the answer from the plan with the query delivering exactly the result.
	 * @param inMemory
	 *        Computes the answer from the result, if the database cannot decide alone.
	 */
	private <R> R execute(EvalContext definitions, Order order, Function<Plan, R> inDatabase,
			Function<? super List<TLObject>, R> inMemory) {
		KBQuery executed = executed();
		if (executed != this) {
			return executed.execute(definitions, order, inDatabase, inMemory);
		}

		Plan plan = plan(definitions);
		switch (plan.kind()) {
			case NONE:
				return inMemory.apply(applyFilters(new ArrayList<>(), definitions));
			case DATABASE:
				return inDatabase.apply(plan);
			case MEMORY:
				return inMemory.apply(search(definitions, restrict(plan.types()), order));
		}
		throw new UnreachableAssertion("No such execution: " + plan.kind());
	}

	/**
	 * This query, or its {@link #unrestricted() unrestricted variant}, if no read can be denied.
	 */
	private KBQuery executed() {
		return unrestricted() != null && (!usesSecurity() || ThreadContext.isAdmin()) ? unrestricted() : this;
	}

	private List<TLObject> search(EvalContext definitions, SetExpression query, Order order) {
		List<CompiledValue> deferredFilterParts = new ArrayList<>();
		for (CompiledValue part : dynamicFilters()) {
			try {
				query = ExpressionFactory.filter(query, part.buildExpression(definitions));
			} catch (CompiledValue.IncompatibleTypes ex) {
				// Could not be resolved to valid expression. Store for later in memory evaluation.
				deferredFilterParts.add(part);
				Expression preselection = part.buildPreselection(definitions);
				if (preselection != null) {
					query = ExpressionFactory.filter(query, preselection);
				}
			}
		}

		// The result is filtered for discoverable objects at the end, if the expression uses
		// security. The deferred filter parts are the query's own (non-security) predicates.
		List<TLObject> result = load(definitions, query, deferredFilterParts, order);
		return applyFilters(usesSecurity() ? All.filterDiscoverable(result) : result, definitions);
	}

	private static List<TLObject> load(EvalContext definitions, SetExpression query,
			List<CompiledValue> deferredFilterParts, Order order) {
		List<TLObject> result = new ArrayList<>();
		try (CloseableIterator<TLObject> dbResult =
			definitions.getKnowledgeBase().searchStream(ExpressionFactory.queryResolved(query, order, TLObject.class))) {
			dbResult:
			while (dbResult.hasNext()) {
				TLObject match = dbResult.next();
				for (CompiledValue deferred : deferredFilterParts) {
					if (!SearchExpression.asBoolean(deferred.eval(match, definitions))) {
						continue dbResult;
					}
				}
				result.add(match);
			}
		}
		return result;
	}

	/**
	 * How this query is executed for the current user.
	 *
	 * <p>
	 * Without {@link #usesSecurity() security}, the database decides alone, if it can evaluate all
	 * filters.
	 * </p>
	 *
	 * <p>
	 * With security, the database decides alone, if the user may discover all objects of the queried types that fulfill
	 * the conditions, and may read everything the conditions read. The rights are asked for each concrete
	 * type, since the rights of a specialization may differ. They are determined for each execution,
	 * since any commit may change them.
	 * </p>
	 *
	 * <p>
	 * The rights are defined for committed data. In a transaction with uncommitted changes, and on
	 * another branch than the trunk, the hits are checked in memory.
	 * </p>
	 *
	 * @param definitions
	 *        The context of the execution, with the values of the variables used by the conditions.
	 */
	public Execution getExecution(EvalContext definitions) {
		return plan(definitions).kind();
	}

	private Plan plan(EvalContext definitions) {
		Set<TLClass> allTypes = instances().types();
		if (!usesSecurity()) {
			SetExpression query = filters().isEmpty() ? completeQuery(definitions, allTypes) : null;
			return new Plan(query == null ? Execution.MEMORY : Execution.DATABASE, allTypes, query, null);
		}
		if (!(definitions.getKnowledgeBase() instanceof DBKnowledgeBase kb)
			|| kb != PersistencyLayer.getKnowledgeBase()
			|| hasUncommittedChanges(kb)
			|| !kb.getTrunk().equals(kb.getContextBranch())
			|| !(ThreadContext.isSecurityBypassed() || SecurityConfigurationService.Module.INSTANCE.isActive())) {
			return new Plan(Execution.MEMORY, allTypes);
		}

		Person user = TLContext.currentUser();
		ModelAccessRights rights = ModelAccessRights.getInstance();
		KBQuery variant = unrestricted() == null ? this : unrestricted();
		ReferenceContext references = ReferenceContext.forEvaluation();
		for (CompiledValue condition : variant.conditions()) {
			references = condition.addFixedReferences(references, definitions);
		}

		Set<TLClass> visibleTypes = new LinkedHashSet<>();
		boolean allVisible = true;
		for (TLClass type : allTypes) {
			AccessScope scope = rights.getAccessScope(user, type, SimpleBoundCommandGroup.DISCOVER, references);
			if (scope != AccessScope.NONE) {
				visibleTypes.add(type);
				allVisible &= scope == AccessScope.ALL;
			}
		}
		if (visibleTypes.isEmpty()) {
			return new Plan(Execution.NONE, visibleTypes);
		}
		if (allVisible && variant.filters().isEmpty()) {
			QueryRights queryRights = new QueryRights(user, rights, references, visibleTypes);
			if (variant.conditions().stream().allMatch(c -> c.isReadable(queryRights, definitions))) {
				SetExpression query = variant.completeQuery(definitions, visibleTypes);
				if (query != null) {
					return new Plan(Execution.DATABASE, visibleTypes, query, queryRights);
				}
			}
		}
		return new Plan(Execution.MEMORY, visibleTypes);
	}

	/**
	 * The query with all conditions for the instances of the given types, <code>null</code>, if the
	 * database cannot evaluate a condition with the current values of the variables.
	 */
	private SetExpression completeQuery(EvalContext definitions, Set<TLClass> types) {
		SetExpression query = restrict(types);
		for (CompiledValue part : dynamicFilters()) {
			try {
				query = ExpressionFactory.filter(query, part.buildExpression(definitions));
			} catch (CompiledValue.IncompatibleTypes ex) {
				return null;
			}
		}
		return query;
	}

	/**
	 * The {@link #query() query} for the instances of the given types only.
	 */
	private SetExpression restrict(Set<TLClass> types) {
		if (types.size() == instances().types().size()) {
			return query();
		}
		return ExpressionFactory.filter(query(), AttributeOperations.instancesFilter(instances().table(), types));
	}

	private List<TLObject> applyFilters(List<TLObject> objects, EvalContext definitions) {
		if (filters().isEmpty()) {
			return objects;
		}
		List<SearchExpression> functions = new ArrayList<>(filters().size());
		for (SearchExpression filter : filters()) {
			functions.add(filter.evalFunction(definitions));
		}
		List<TLObject> result = new ArrayList<>();
		candidates:
		for (TLObject candidate : objects) {
			for (SearchExpression function : functions) {
				if (!Filter.matches(function, definitions, candidate)) {
					continue candidates;
				}
			}
			result.add(candidate);
		}
		return result;
	}

	@Override
	public KBQuery mapParts(UnaryOperator<SearchExpression> mapping) {
		List<SearchExpression> newFilters = SearchExpression.mapAll(filters, mapping);
		KBQuery newUnrestricted = unrestricted == null ? null : (KBQuery) mapping.apply(unrestricted);
		return newFilters == filters && newUnrestricted == unrestricted ? this
			: new KBQuery(instances, query, conditions, dynamicFilters, newFilters, newUnrestricted, usesSecurity);
	}

	/**
	 * This query with an additional filter applied after all other {@link #filters()}.
	 */
	public KBQuery withFilter(SearchExpression filter) {
		List<SearchExpression> newFilters = new ArrayList<>(filters);
		newFilters.add(filter);
		return new KBQuery(instances, query, conditions, dynamicFilters, newFilters, unrestricted, usesSecurity);
	}

	/**
	 * This query with the given {@link #unrestricted()} variant.
	 */
	public KBQuery withUnrestricted(KBQuery newUnrestricted) {
		return new KBQuery(instances, query, conditions, dynamicFilters, filters, newUnrestricted, usesSecurity);
	}

	@Override
	public KBQuery withSecurity(boolean newUsesSecurity) {
		return newUsesSecurity == usesSecurity ? this
			: new KBQuery(instances, query, conditions, dynamicFilters, filters, unrestricted, newUsesSecurity);
	}

	@Override
	public String toString() {
		return ToString.toString(this);
	}

}
