/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.visit.Visitor;

/**
 * {@link SearchExpression} sorting {@link List}s.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class Sort extends SearchExpression {

	private SearchExpression _list;

	private SearchExpression _comparator;

	/**
	 * Creates a {@link Sort}.
	 */
	public Sort(SearchExpression list, SearchExpression comparator) {
		_list = list;
		_comparator = comparator;
	}

	/**
	 * The expression evaluating to a {@link Collection} to be sorted.
	 */
	public SearchExpression getList() {
		return _list;
	}

	/**
	 * @see #getList()
	 */
	public void setList(SearchExpression list) {
		_list = list;
	}

	/**
	 * Function expression building a sort key for a list element.
	 * 
	 * <p>
	 * The {@link #getList()} is sorted according to the natural compare order of the values
	 * computed by the {@link #getComparator()} for the respective elements.
	 * </p>
	 */
	public SearchExpression getComparator() {
		return _comparator;
	}

	/**
	 * @see #getComparator()
	 */
	public void setComparator(SearchExpression comparator) {
		_comparator = comparator;
	}

	@Override
	public Object internalEval(EvalContext definitions, Args args) {
		Head head = head();
		return head != null ? head.getAll(definitions) : sort(asList(_list.evalWith(definitions, args)), definitions);
	}

	/**
	 * The first elements of the result, if the database can decide which objects these are.
	 *
	 * <p>
	 * This is possible for the results of {@link TableQueries queries} sorted by an attribute.
	 * </p>
	 *
	 * @return <code>null</code>, if this expression must be evaluated instead. Nothing has been evaluated in
	 *         this case.
	 */
	public Head head() {
		List<KBQuery> queries = TableQueries.of(_list);
		if (queries == null) {
			return null;
		}
		SortKey key = SortKey.of(_comparator);
		return key == null ? null : new Head(queries, key);
	}

	/**
	 * Access to the first elements of the result of a {@link Sort}.
	 */
	public final class Head {

		private final List<KBQuery> _queries;

		private final SortKey _key;

		private Head(List<KBQuery> queries, SortKey key) {
			_queries = queries;
			_key = key;
		}

		/**
		 * The complete result.
		 *
		 * @implNote Equal elements have the same order as in {@link #get(int, EvalContext)}, so that parts of
		 *           the result requested one after the other neither overlap nor miss an element.
		 */
		public List<?> getAll(EvalContext definitions) {
			return merge(query -> query.byIdentifier(definitions), definitions);
		}

		/**
		 * The first elements of the complete result: at least the given number, or all, if there are less.
		 *
		 * @param count
		 *        At least one.
		 *
		 * @implNote Each query delivers at least its own first objects in the order of the result. The
		 *           comparison function decides about the order of their combination: it is the same as in
		 *           the complete result, since both keep the order of equal elements. The first
		 *           <code>count</code> elements are correct, a following one may be missing.
		 */
		public List<?> get(int count, EvalContext definitions) {
			return merge(query -> query.first(count, _key, definitions), definitions);
		}

		private List<?> merge(Function<KBQuery, List<TLObject>> objects, EvalContext definitions) {
			List<Object> candidates = new ArrayList<>();
			for (KBQuery query : _queries) {
				candidates.addAll(objects.apply(query));
			}
			definitions.checkResult(candidates);
			return sort(candidates, definitions);
		}
	}

	private List<?> sort(List<?> result, EvalContext definitions) {
		if (result.size() > 1) {
			ArrayList<?> list = new ArrayList<>(result);
			TextOrder.sort(list, cmp(definitions));
			return list;
		} else {
			return result;
		}
	}

	private Comparator<Object> cmp(EvalContext definitions) {
		SearchExpression comparator = _comparator.evalFunction(definitions);
		return new Comparator<>() {
			@Override
			public int compare(Object o1, Object o2) {
				Object result = comparator.eval(definitions, o1, o2);
				if (result == null) {
					return 0;
				}
				return ((Number) result).intValue();
			}
		};
	}

	@Override
	public <R, A> R visit(Visitor<R, A> visitor, A arg) {
		return visitor.visitSort(this, arg);
	}

}
