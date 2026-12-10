/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.table;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The rules selecting a row of a {@link RowHierarchy} together with the rows below it, and telling
 * how completely the rows below a row are selected.
 *
 * <p>
 * The <i>subtree</i> of a row X in the sense of the selection consists of X and of all rows below
 * X that are reachable from X without passing a <i>stop</i> row and that the <i>filter</i>
 * accepts. A stop row itself is reached - it is treated as any other row -, but the rows below it
 * are not. A row the filter rejects is not part of the subtree, the rows below it are reached
 * nevertheless. Without filter and stop rows, every row below X counts.
 * </p>
 *
 * <ul>
 * <li>{@link #subtreeKeys(RowHierarchy, Row) Selecting the subtree} of X selects the rows of its
 * subtree. Where X is a stop row, that is X alone.</li>
 * <li>{@link #allKeys(RowHierarchy, Row) Deselecting the subtree} of X takes X and every row below
 * it out of the selection, regardless of the filter and the stop rows.</li>
 * <li>The {@link Evaluation#descendants(Row) descendants state} of X tells whether none, some or
 * all of the rows of its subtree below X are selected; a row selected outside of it changes
 * nothing.</li>
 * </ul>
 *
 * <p>
 * Of a tree that is not {@link RowHierarchy#isFinite() finite}, only expanded rows are descended
 * into: a collapsed row is taken as a leaf, since the rows below it may be unbounded.
 * </p>
 *
 * @param <R>
 *        The row business object type.
 */
public final class SubtreeSelection<R> {

	/**
	 * How completely a set of rows is selected.
	 */
	public enum State {

		/** None of the rows is selected. */
		NONE,

		/** Some, but not all of the rows are selected. */
		SOME,

		/** All of the rows are selected. */
		ALL;

	}

	@SuppressWarnings("rawtypes")
	private static final SubtreeSelection EVERY_ROW = new SubtreeSelection<>(null, null);

	/** Which rows count for a subtree, {@code null} for every row. */
	private final Predicate<? super R> _filter;

	/** Which rows the subtree does not descend below, {@code null} for none. */
	private final Predicate<? super R> _stop;

	/**
	 * Creates a {@link SubtreeSelection}.
	 *
	 * @param filter
	 *        Accepts the {@link Row#data() business objects} of the rows that count for a subtree,
	 *        {@code null} for every row.
	 * @param stop
	 *        Accepts the {@link Row#data() business objects} of the rows a subtree does not descend
	 *        below, {@code null} for none.
	 */
	public SubtreeSelection(Predicate<? super R> filter, Predicate<? super R> stop) {
		_filter = filter;
		_stop = stop;
	}

	/**
	 * The {@link SubtreeSelection} in which every row below a row counts for its subtree.
	 */
	@SuppressWarnings("unchecked")
	public static <R> SubtreeSelection<R> everyRow() {
		return EVERY_ROW;
	}

	/**
	 * Whether the given row counts for a subtree it is reached in.
	 */
	public boolean counts(Row<R> row) {
		return _filter == null || _filter.test(row.data());
	}

	/**
	 * Whether a subtree does not descend below the given row.
	 */
	public boolean stops(Row<R> row) {
		return _stop != null && _stop.test(row.data());
	}

	/**
	 * The {@link Row#key() keys} of the rows of the subtree of the given row: the row itself, if it
	 * {@link #counts(Row) counts}, and the counting rows reachable below it.
	 *
	 * @param hierarchy
	 *        The tree of the row.
	 * @param row
	 *        A row of the hierarchy.
	 * @return The keys, a row before the rows below it.
	 */
	public Set<Object> subtreeKeys(RowHierarchy<R> hierarchy, Row<R> row) {
		Set<Object> result = new LinkedHashSet<>();
		addSubtree(hierarchy, row, result);
		return result;
	}

	/**
	 * The {@link Row#key() keys} of the rows of the subtrees of all top-level rows, see
	 * {@link #subtreeKeys(RowHierarchy, Row)}.
	 */
	public Set<Object> treeKeys(RowHierarchy<R> hierarchy) {
		Set<Object> result = new LinkedHashSet<>();
		for (Row<R> root : hierarchy.roots()) {
			addSubtree(hierarchy, root, result);
		}
		return result;
	}

	private void addSubtree(RowHierarchy<R> hierarchy, Row<R> row, Set<Object> result) {
		if (counts(row)) {
			result.add(row.key());
		}
		if (stops(row)) {
			return;
		}
		for (Row<R> child : children(hierarchy, row)) {
			addSubtree(hierarchy, child, result);
		}
	}

	/**
	 * The {@link Row#key() keys} of the given row and of every row below it, whether it counts for
	 * the subtree or not.
	 *
	 * @param hierarchy
	 *        The tree of the row.
	 * @param row
	 *        A row of the hierarchy.
	 * @return The keys, a row before the rows below it.
	 */
	public Set<Object> allKeys(RowHierarchy<R> hierarchy, Row<R> row) {
		Set<Object> result = new LinkedHashSet<>();
		addAll(hierarchy, row, result);
		return result;
	}

	/**
	 * The {@link Row#key() keys} of all rows of the tree, see {@link #allKeys(RowHierarchy, Row)}.
	 */
	public Set<Object> allTreeKeys(RowHierarchy<R> hierarchy) {
		Set<Object> result = new LinkedHashSet<>();
		for (Row<R> root : hierarchy.roots()) {
			addAll(hierarchy, root, result);
		}
		return result;
	}

	private void addAll(RowHierarchy<R> hierarchy, Row<R> row, Set<Object> result) {
		result.add(row.key());
		for (Row<R> child : children(hierarchy, row)) {
			addAll(hierarchy, child, result);
		}
	}

	/**
	 * The rows below the given one a walk of the tree visits: none below a collapsed row of a tree
	 * that is not {@link RowHierarchy#isFinite() finite}.
	 */
	private static <R> List<Row<R>> children(RowHierarchy<R> hierarchy, Row<R> row) {
		if (!hierarchy.isFinite() && !row.expanded()) {
			return List.of();
		}
		return hierarchy.children(row);
	}

	/**
	 * Evaluates how completely the subtrees of the rows of the given tree are selected.
	 *
	 * @param hierarchy
	 *        The tree.
	 * @param selection
	 *        The {@link Row#key() keys} of the selected rows. The evaluation describes this
	 *        selection; it is not copied.
	 * @return The evaluation, which computes what it is asked for once.
	 */
	public Evaluation evaluate(RowHierarchy<R> hierarchy, Collection<?> selection) {
		return new Evaluation(hierarchy, selection);
	}

	/**
	 * How completely the subtrees of the rows of a tree are selected under a given selection.
	 *
	 * <p>
	 * Remembers what it computed, so it describes the tree and the selection as they were when
	 * it was asked first; a changed tree or selection needs a new evaluation.
	 * </p>
	 */
	public final class Evaluation {

		private final RowHierarchy<R> _hierarchy;

		private final Collection<?> _selection;

		/**
		 * The number of counting rows reachable below a row, and how many of them are selected, by
		 * the key of the row.
		 */
		private final Map<Object, int[]> _below = new HashMap<>();

		Evaluation(RowHierarchy<R> hierarchy, Collection<?> selection) {
			_hierarchy = hierarchy;
			_selection = selection;
		}

		/**
		 * The selection this evaluation describes.
		 */
		public Collection<?> selection() {
			return _selection;
		}

		/**
		 * How completely the rows of the subtree of the given row below it are selected.
		 *
		 * <p>
		 * A row without such rows - a leaf, a stop row, a row whose descendants the filter rejects
		 * - is completely selected as soon as it is selected itself: its state is
		 * {@link State#ALL} while it is selected, {@link State#NONE} otherwise.
		 * </p>
		 */
		public State descendants(Row<R> row) {
			if (_selection.isEmpty()) {
				return State.NONE;
			}
			int[] below = below(row);
			if (below[0] == 0) {
				return isSelected(row) ? State.ALL : State.NONE;
			}
			return state(below);
		}

		/**
		 * How completely the subtree of the given row is selected, the row itself included where
		 * it {@link SubtreeSelection#counts(Row) counts}.
		 *
		 * <p>
		 * {@link State#NONE} while neither the row nor any row of its subtree below it is selected,
		 * {@link State#ALL} while all rows of its subtree are, and {@link State#SOME} otherwise. A
		 * row the filter rejects is not part of its own subtree: whether it is selected itself
		 * does not keep its subtree from being completely selected, but makes it partially
		 * selected while nothing below it is.
		 * </p>
		 */
		public State subtree(Row<R> row) {
			State descendants = descendants(row);
			boolean selected = isSelected(row);
			if (!selected && descendants == State.NONE) {
				return State.NONE;
			}
			if (descendants == State.ALL && (selected || !counts(row))) {
				return State.ALL;
			}
			return State.SOME;
		}

		/**
		 * How completely the subtrees of all top-level rows are selected: {@link State#ALL} while
		 * every row of them is selected, and there is one.
		 */
		public State tree() {
			if (_selection.isEmpty()) {
				return State.NONE;
			}
			int[] total = new int[2];
			for (Row<R> root : _hierarchy.roots()) {
				add(total, root);
			}
			return state(total);
		}

		private State state(int[] counts) {
			if (counts[1] == 0) {
				return State.NONE;
			}
			return counts[1] == counts[0] ? State.ALL : State.SOME;
		}

		private boolean isSelected(Row<R> row) {
			return _selection.contains(row.key());
		}

		/**
		 * The number of counting rows reachable below the given row, and how many of them are
		 * selected.
		 */
		private int[] below(Row<R> row) {
			int[] result = _below.get(row.key());
			if (result == null) {
				result = new int[2];
				if (!stops(row)) {
					for (Row<R> child : children(_hierarchy, row)) {
						add(result, child);
					}
				}
				_below.put(row.key(), result);
			}
			return result;
		}

		/**
		 * Adds the given row - where it counts - and the counting rows reachable below it to the
		 * given counts.
		 */
		private void add(int[] counts, Row<R> row) {
			if (counts(row)) {
				counts[0]++;
				if (isSelected(row)) {
					counts[1]++;
				}
			}
			int[] below = below(row);
			counts[0] += below[0];
			counts[1] += below[1];
		}

	}

}
