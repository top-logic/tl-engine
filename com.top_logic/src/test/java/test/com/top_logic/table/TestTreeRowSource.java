/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.table;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import junit.framework.TestCase;

import com.top_logic.table.Column;
import com.top_logic.table.ColumnFilter;
import com.top_logic.table.FilterInput;
import com.top_logic.table.FilterSpec;
import com.top_logic.table.FilterState;
import com.top_logic.table.Row;
import com.top_logic.table.SortSpec;
import com.top_logic.table.TreeStructure;
import com.top_logic.table.impl.DefaultColumn;
import com.top_logic.table.impl.TreeRowSource;

/**
 * Test for {@link TreeRowSource}: expansion-based flattening, sibling sort and
 * ancestor-keeping filter, all through the flat {@link com.top_logic.table.RowSource} API.
 */
public class TestTreeRowSource extends TestCase {

	/** A simple mutable tree node with a name. */
	private static final class Node {
		final String _name;

		final List<Node> _children = new ArrayList<>();

		Node(String name, Node... children) {
			_name = name;
			for (Node child : children) {
				_children.add(child);
			}
		}
	}

	private record Contains(String needle) implements FilterState {
		@Override
		public boolean isEmpty() {
			return needle.isEmpty();
		}
	}

	private final Node _root1 =
		new Node("a", new Node("a2"), new Node("a1", new Node("a1x")));

	private final Node _root2 = new Node("b");

	private final TreeStructure<Node, Node> _structure = new TreeStructure<>() {
		@Override
		public List<Node> roots() {
			return List.of(_root1, _root2);
		}

		@Override
		public List<Node> children(Node node) {
			return node._children;
		}

		@Override
		public boolean isLeaf(Node node) {
			return node._children.isEmpty();
		}

		@Override
		public Node businessObject(Node node) {
			return node;
		}
	};

	private final Column<Node, String> _name =
		DefaultColumn.<Node, String> builder("name", node -> node._name)
			.sort(() -> Comparator.naturalOrder())
			.filter(new ColumnFilter<>() {
				@Override
				public FilterInput input() {
					return new FilterInput.Text();
				}

				@Override
				public Predicate<String> predicate(FilterState state) {
					return value -> value != null && value.contains(((Contains) state).needle());
				}
			})
			.build();

	private List<Column<Node, ?>> columns() {
		return List.of(_name);
	}

	private List<String> names(TreeRowSource<Node, Node> source) {
		List<Row<Node>> rows = source.window(0, source.size());
		return rows.stream().map(r -> r.data()._name).toList();
	}

	public void testRootsOnlyWhenCollapsed() {
		TreeRowSource<Node, Node> source = new TreeRowSource<>(_structure, columns());
		assertEquals(List.of("a", "b"), names(source));
		Row<Node> a = source.window(0, 1).get(0);
		assertTrue(a.expandable());
		assertFalse(a.expanded());
		assertEquals(0, a.depth());
	}

	public void testExpandRevealsChildren() {
		TreeRowSource<Node, Node> source = new TreeRowSource<>(_structure, columns());
		source.setExpanded(_root1, true);
		assertEquals(List.of("a", "a2", "a1", "b"), names(source));

		List<Row<Node>> rows = source.window(0, source.size());
		assertEquals(1, rows.get(1).depth());
		assertTrue(rows.get(0).expanded());
		// "a1" is expandable (has child a1x) but not yet expanded.
		Row<Node> a1 = rows.get(2);
		assertTrue(a1.expandable());
		assertFalse(a1.expanded());
	}

	/**
	 * Tests that a source created with the {@link TreeRowSource#expandedKeys() expanded rows} of
	 * another one displays the tree expanded as the other one does.
	 */
	public void testExpansionTakenOver() {
		TreeRowSource<Node, Node> source = new TreeRowSource<>(_structure, columns());
		source.setExpanded(_root1, true);
		assertEquals(Set.of(_root1), source.expandedKeys());

		TreeRowSource<Node, Node> next = new TreeRowSource<>(_structure, columns(), source.expandedKeys());
		assertEquals(List.of("a", "a2", "a1", "b"), names(next));

		next.setExpanded(_root1, false);
		assertEquals("The expansion is the source's own.", Set.of(_root1), source.expandedKeys());
		assertEquals(Set.of(), next.expandedKeys());
	}

	/**
	 * Tests that {@link TreeRowSource#expand(java.util.Collection)} expands the rows with the given
	 * keys, keeping the rows expanded before, and announces the change once.
	 */
	public void testExpandSeveralRows() {
		TreeRowSource<Node, Node> source = new TreeRowSource<>(_structure, columns());
		Node a1 = _root1._children.get(1);
		int[] invalidations = { 0 };
		source.addListener((from, to) -> invalidations[0]++);

		source.expand(List.of(_root1, a1));
		assertEquals(List.of("a", "a2", "a1", "a1x", "b"), names(source));
		assertEquals(1, invalidations[0]);

		source.expand(List.of(_root1));
		assertEquals("Nothing changed, nothing is announced.", 1, invalidations[0]);
	}

	/**
	 * Tests that {@link TreeRowSource#setExpandedKeys(java.util.Collection)} expands exactly the
	 * rows with the given keys, collapsing the others.
	 */
	public void testSetExpandedKeys() {
		TreeRowSource<Node, Node> source = new TreeRowSource<>(_structure, columns());
		Node a1 = _root1._children.get(1);
		source.expand(List.of(_root1, a1));

		source.setExpandedKeys(List.of(_root1));
		assertEquals(List.of("a", "a2", "a1", "b"), names(source));
		assertEquals(Set.of(_root1), source.expandedKeys());

		source.setExpandedKeys(List.of());
		assertEquals(List.of("a", "b"), names(source));
	}

	public void testSiblingSort() {
		TreeRowSource<Node, Node> source = new TreeRowSource<>(_structure, columns());
		source.setExpanded(_root1, true);
		source.withOrder(SortSpec.ascending("name"));
		// Children of "a" sorted: a1 before a2.
		assertEquals(List.of("a", "a1", "a2", "b"), names(source));
	}

	public void testFilterKeepsAncestorsAndRevealsMatches() {
		TreeRowSource<Node, Node> source = new TreeRowSource<>(_structure, columns());
		// No node is expanded, but filtering must reveal the deep match "a1x".
		source.withFilter(new FilterSpec(Map.of("name", new Contains("a1x"))));
		// Path a -> a1 -> a1x is shown; a2 and b are dropped.
		assertEquals(List.of("a", "a1", "a1x"), names(source));
	}

	public void testClearingFilterRestoresCollapsedView() {
		TreeRowSource<Node, Node> source = new TreeRowSource<>(_structure, columns());
		source.withFilter(new FilterSpec(Map.of("name", new Contains("a1x"))));
		source.withFilter(FilterSpec.NONE);
		assertEquals(List.of("a", "b"), names(source));
	}

	/**
	 * Tests that {@link TreeRowSource#containedKeys(java.util.Collection)} answers for the tree, not
	 * for the rows displayed of it: a node below a collapsed node, or one the filter hides, is
	 * contained, a node that is not part of the tree is not.
	 */
	public void testContainedKeysIgnoresExpansionAndFilter() {
		TreeRowSource<Node, Node> source = new TreeRowSource<>(_structure, columns());
		Node deep = _root1._children.get(1)._children.get(0);
		Node foreign = new Node("x");

		assertEquals(java.util.Set.of(deep), source.containedKeys(List.of(deep, foreign)));

		source.withFilter(new FilterSpec(Map.of("name", new Contains("b"))));
		assertEquals(List.of("b"), names(source));
		assertEquals(java.util.Set.of(deep), source.containedKeys(List.of(deep, foreign)));
	}

	/**
	 * Tests that {@link TreeRowSource#containedData(java.util.Collection)} leads from the keys of the
	 * nodes to their business objects, below a collapsed node as well.
	 */
	public void testContainedDataFindsTheBusinessObjects() {
		TreeRowSource<Node, Node> source = new TreeRowSource<>(namedStructure(true), columns());
		assertEquals("Nothing is expanded.", List.of("a", "b"), names(source));

		Map<Object, Node> data = source.containedData(List.of("b", "x", "a1x"));

		assertEquals(List.of("b", "a1x"), List.copyOf(data.keySet()));
		assertSame(_root2, data.get("b"));
		assertSame(_root1._children.get(1)._children.get(0), data.get("a1x"));
	}

	/**
	 * Tests that {@link TreeRowSource#containedData(java.util.Collection)} searches a tree that
	 * cannot be enumerated in its expanded nodes only.
	 */
	public void testContainedDataOfAnInfiniteTree() {
		TreeRowSource<Node, Node> source = new TreeRowSource<>(namedStructure(false), columns());

		assertEquals(Set.of("b"), source.containedData(List.of("a1", "b")).keySet());

		source.setExpanded("a", true);

		assertEquals(Set.of("a1", "b"), source.containedData(List.of("a1", "b")).keySet());
	}

	/** The tree of the test, its nodes keyed by their names. */
	private TreeStructure<Node, Node> namedStructure(boolean finite) {
		return new TreeStructure<>() {
			@Override
			public List<Node> roots() {
				return _structure.roots();
			}

			@Override
			public List<Node> children(Node node) {
				return _structure.children(node);
			}

			@Override
			public boolean isLeaf(Node node) {
				return _structure.isLeaf(node);
			}

			@Override
			public Node businessObject(Node node) {
				return node;
			}

			@Override
			public Object key(Node node) {
				return node._name;
			}

			@Override
			public boolean isFinite() {
				return finite;
			}
		};
	}

	/**
	 * Tests that {@link TreeRowSource#matchCount(FilterSpec)} counts the nodes matching the given
	 * filter themselves - not the ancestors displayed to lead to them -, whatever the source is
	 * currently filtered by and whichever nodes are expanded, and that counting leaves the displayed
	 * rows as they are.
	 */
	public void testMatchCountOfAFilterCountsOwnMatches() {
		TreeRowSource<Node, Node> source = new TreeRowSource<>(_structure, columns());
		source.withFilter(new FilterSpec(Map.of("name", new Contains("b"))));
		assertEquals(List.of("b"), names(source));

		assertEquals("a1 and a1x match below the collapsed a; a is displayed to lead to them, but is "
			+ "no match of its own.", 2, source.matchCount(new FilterSpec(Map.of("name", new Contains("a1")))));
		assertEquals("The empty filter counts every node of the tree.", 5, source.matchCount(FilterSpec.NONE));
		assertEquals("A filter matching nothing counts nothing.", 0,
			source.matchCount(new FilterSpec(Map.of("name", new Contains("z")))));

		assertEquals("Counting does not apply the filter.", List.of("b"), names(source));
	}

	/**
	 * Tests that {@link TreeRowSource#matchingKeys()} lists the nodes
	 * {@link TreeRowSource#matchCount(FilterSpec)} counts for the current filter, in display order,
	 * the descendants of a collapsed node included.
	 */
	public void testMatchingKeysIncludeCollapsedDescendants() {
		TreeRowSource<Node, Node> source = new TreeRowSource<>(_structure, columns());
		assertEquals("Nothing is expanded.", List.of("a", "b"), names(source));

		assertEquals(List.of("a", "a2", "a1", "a1x", "b"), keyNames(source.matchingKeys()));
		assertEquals(source.matchCount(FilterSpec.NONE), source.matchingKeys().size());

		FilterSpec filter = new FilterSpec(Map.of("name", new Contains("a1")));
		source.withFilter(filter);
		assertEquals("An ancestor displayed only for its descendants does not match.",
			List.of("a1", "a1x"), keyNames(source.matchingKeys()));
		assertEquals(source.matchCount(filter), source.matchingKeys().size());
	}

	private static List<String> keyNames(List<Object> keys) {
		return keys.stream().map(key -> ((Node) key)._name).toList();
	}

	/**
	 * Tests that a tree that is not {@link TreeStructure#isFinite() finite} cannot be counted under
	 * a given filter.
	 */
	public void testMatchCountOfAnInfiniteTreeIsUnknown() {
		TreeStructure<Node, Node> infinite = new TreeStructure<>() {
			@Override
			public List<Node> roots() {
				return _structure.roots();
			}

			@Override
			public List<Node> children(Node node) {
				return _structure.children(node);
			}

			@Override
			public boolean isLeaf(Node node) {
				return _structure.isLeaf(node);
			}

			@Override
			public Node businessObject(Node node) {
				return node;
			}

			@Override
			public boolean isFinite() {
				return false;
			}
		};
		TreeRowSource<Node, Node> source = new TreeRowSource<>(infinite, columns());
		assertEquals(com.top_logic.table.RowSource.UNKNOWN_COUNT,
			source.matchCount(new FilterSpec(Map.of("name", new Contains("a1")))));
	}

	/**
	 * A changed tree is displayed after a refresh, with the nodes that were expanded still
	 * expanded.
	 */
	public void testRefreshShowsTheChangedTree() {
		TreeRowSource<Node, Node> source = new TreeRowSource<>(_structure, columns());
		source.setExpanded(_root1, true);
		assertEquals(List.of("a", "a2", "a1", "b"), names(source));

		_root1._children.add(new Node("a3"));
		assertEquals("Not seen before the refresh.", List.of("a", "a2", "a1", "b"), names(source));

		source.refresh();
		assertEquals(List.of("a", "a2", "a1", "a3", "b"), names(source));
	}

}
