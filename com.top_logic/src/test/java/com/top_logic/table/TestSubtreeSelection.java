/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.table;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import junit.framework.TestCase;

import com.top_logic.table.SubtreeSelection.State;
import com.top_logic.table.impl.TreeRowSource;

/**
 * Test for {@link SubtreeSelection} with a {@link SubtreeSelection#restrictedTo(Predicate) condition
 * on the rows that count}.
 */
public class TestSubtreeSelection extends TestCase {

	/** The children of each inner node; the root is {@code r}. */
	private static final Map<String, List<String>> CHILDREN = Map.of(
		"r", List.of("a", "b"),
		"a", List.of("a1", "a2"),
		"b", List.of("b1"));

	private RowHierarchy<String> _tree;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_tree = new TreeRowSource<>(new TreeStructure<String, String>() {
			@Override
			public List<String> roots() {
				return List.of("r");
			}

			@Override
			public List<String> children(String node) {
				return CHILDREN.getOrDefault(node, List.of());
			}

			@Override
			public boolean isLeaf(String node) {
				return !CHILDREN.containsKey(node);
			}

			@Override
			public String businessObject(String node) {
				return node;
			}
		}, List.of());
	}

	/** Without a condition, the rules stay what they are. */
	public void testNoCondition() {
		SubtreeSelection<String> rules = new SubtreeSelection<>(row -> true, null);

		assertSame(rules, rules.restrictedTo(null));
	}

	/** A refused row is not selected, the rows below it are. */
	public void testRefusedRowIsDescendedThrough() {
		SubtreeSelection<String> rules = SubtreeSelection.<String> everyRow().restrictedTo(except("a", "b1"));

		assertEquals(Set.of("r", "a1", "a2", "b"), rules.treeKeys(_tree));
		assertEquals(Set.of("a1", "a2"), rules.subtreeKeys(_tree, row("a")));
	}

	/** The condition adds to the filter, and the stop rows stay in effect. */
	public void testConditionAddsToTheRules() {
		SubtreeSelection<String> rules =
			new SubtreeSelection<>(except("a1"), "b"::equals).restrictedTo(except("a2"));

		assertEquals(Set.of("r", "a", "b"), rules.treeKeys(_tree));
	}

	/** Deselecting takes every row out of the selection, also one the condition refuses. */
	public void testDeselectionIgnoresTheCondition() {
		SubtreeSelection<String> rules = SubtreeSelection.<String> everyRow().restrictedTo(except("a1"));

		assertEquals(Set.of("a", "a1", "a2"), rules.allKeys(_tree, row("a")));
	}

	/** A refused row does not count for how completely a subtree is selected. */
	public void testRefusedRowsDoNotCount() {
		SubtreeSelection<String> rules = SubtreeSelection.<String> everyRow().restrictedTo(except("a1"));

		assertEquals(State.ALL, rules.evaluate(_tree, Set.of("a2")).descendants(row("a")));
		assertEquals(State.ALL, rules.evaluate(_tree, Set.of("r", "a", "a2", "b", "b1")).tree());
		assertEquals(State.SOME, rules.evaluate(_tree, Set.of("r", "a", "b", "b1")).tree());
	}

	/** A row all rows below which are refused is completely selected as soon as it is itself. */
	public void testRowAboveRefusedRowsOnly() {
		SubtreeSelection<String> rules = SubtreeSelection.<String> everyRow().restrictedTo(except("b1"));

		assertEquals(State.ALL, rules.evaluate(_tree, Set.of("b")).descendants(row("b")));
		assertEquals(State.NONE, rules.evaluate(_tree, Set.of("a")).descendants(row("b")));
	}

	/** A tree all rows of which are refused is never completely selected. */
	public void testEveryRowRefused() {
		SubtreeSelection<String> rules = SubtreeSelection.<String> everyRow().restrictedTo(row -> false);

		assertEquals(Set.of(), rules.treeKeys(_tree));
		assertEquals(State.NONE, rules.evaluate(_tree, Set.of("elsewhere")).tree());
	}

	/** Accepts every row but the given ones. */
	private static Predicate<String> except(String... refused) {
		return row -> !List.of(refused).contains(row);
	}

	/** The row of the given node, which is the root or one of its children. */
	private Row<String> row(String node) {
		Row<String> root = _tree.roots().get(0);
		if (root.data().equals(node)) {
			return root;
		}
		return _tree.children(root).stream().filter(row -> row.data().equals(node)).findFirst().orElseThrow();
	}

}
