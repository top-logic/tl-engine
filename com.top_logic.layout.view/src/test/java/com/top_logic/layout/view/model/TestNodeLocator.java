/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import junit.framework.TestCase;

import com.top_logic.layout.tree.model.AbstractMutableTLTreeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel.DefaultTreeUINode;
import com.top_logic.layout.tree.model.TreeBuilder;

/**
 * Tests {@link NodeLocator#byParents(java.util.function.Function)} with objects that have several
 * holders.
 */
public class TestNodeLocator extends TestCase {

	private static final String ROOT = "root";

	/** The child lists the tree is built from. */
	private final Map<Object, List<Object>> _children = new HashMap<>();

	/** What the parent function yields. */
	private final Map<Object, Object> _holders = new HashMap<>();

	/** The objects the parent function was asked for. */
	private final List<Object> _asked = new ArrayList<>();

	/** The objects whose child lists were computed. */
	private final List<Object> _computed = new ArrayList<>();

	/** The first holder in the order given is taken, and the other one is not looked at. */
	public void testFirstHolder() {
		children(ROOT, "a", "b");
		children("a", "x");
		children("b", "x");
		_holders.put("a", ROOT);
		_holders.put("b", List.of(ROOT));

		_holders.put("x", List.of("b", "a"));
		assertPlace("x", ROOT, "b", "x");
		assertEquals(List.of("x", "b"), _asked);
		assertEquals("Only the child lists on the way are computed.", List.of(ROOT, "b"), _computed);

		_holders.put("x", List.of("a", "b"));
		assertPlace("x", ROOT, "a", "x");
	}

	/** Holders that are not in the tree, that are unknown and that hold only each other are passed over. */
	public void testHoldersLeadingNowhere() {
		children(ROOT, "b");
		children("b", "x");
		_holders.put("b", ROOT);
		_holders.put("c1", List.of("c2", "x"));
		_holders.put("c2", List.of("c1"));
		_holders.put("self", "self");
		_holders.put("x", Arrays.asList(null, "foreign", "c1", "self", "b"));
		assertPlace("x", ROOT, "b", "x");
	}

	/** Without a holder leading to the root, there is no place, and the search ends. */
	public void testNoPlace() {
		children(ROOT, "b");
		_holders.put("c1", List.of("c2"));
		_holders.put("c2", List.of("c1", "c2"));
		_holders.put("x", List.of("c1", "c2"));
		_holders.put("empty", List.of());
		assertPlace("x");
		assertPlace("empty");
		assertPlace("foreign");
		assertPlace(null);
		assertEquals("Nothing was computed for them.", List.of(), _computed);
	}

	/** A holder whose child list does not hold the object is passed over. */
	public void testRefutedHolder() {
		children(ROOT, "a", "b");
		children("a");
		children("b", "x");
		_holders.put("a", ROOT);
		_holders.put("b", ROOT);
		_holders.put("x", List.of("a", "b"));
		assertPlace("x", ROOT, "b", "x");

		_holders.put("x", "a");
		assertPlace("x");
	}

	/** An object refuted as the direct holder may still be on the way through another holder. */
	public void testWayThroughRefutedHolder() {
		children(ROOT, "q");
		children("q", "o");
		children("o", "p");
		children("p", "x", "o");
		_holders.put("q", ROOT);
		_holders.put("o", List.of("p", "q"));
		_holders.put("p", "o");
		_holders.put("x", List.of("o", "p"));
		assertPlace("x", ROOT, "q", "o", "p", "x");
	}

	/** The root object is found without asking for its holders, also where something holds it. */
	public void testRoot() {
		children(ROOT, "a");
		children("a", ROOT);
		_holders.put(ROOT, "a");
		assertPlace(ROOT, ROOT);
		assertEquals(List.of(), _asked);
	}

	/** Each object is asked once, although the number of ways up doubles with each level. */
	public void testManyWays() {
		int levels = 60;
		for (int level = 0; level < levels; level++) {
			List<Object> above = level == 0 ? List.of("foreign") : List.of("l" + (level - 1), "r" + (level - 1));
			_holders.put("l" + level, above);
			_holders.put("r" + level, above);
		}
		assertPlace("l" + (levels - 1));
		assertEquals(2 * levels, _asked.size());
	}

	private void children(Object parent, Object... children) {
		_children.put(parent, List.of(children));
	}

	/**
	 * Asserts the objects from the root down to the node found for the given object, none for an
	 * object without a node.
	 */
	private void assertPlace(Object object, Object... expected) {
		_asked.clear();
		_computed.clear();
		DefaultTreeUINodeModel tree = new DefaultTreeUINodeModel(new Builder(), ROOT);
		_computed.clear();
		DefaultTreeUINode node = NodeLocator.byParents(asked -> {
			_asked.add(asked);
			return _holders.get(asked);
		}).locate(tree.getRoot(), object);

		List<Object> place = new ArrayList<>();
		for (DefaultTreeUINode current = node; current != null; current = current.getParent()) {
			place.add(0, current.getBusinessObject());
		}
		assertEquals(List.of(expected), place);
	}

	/** Builds the tree from the child lists of the test. */
	private final class Builder implements TreeBuilder<DefaultTreeUINode> {

		@Override
		public DefaultTreeUINode createNode(AbstractMutableTLTreeModel<DefaultTreeUINode> model,
				DefaultTreeUINode parent, Object userObject) {
			return new DefaultTreeUINode(model, parent, userObject);
		}

		@Override
		public List<DefaultTreeUINode> createChildList(DefaultTreeUINode node) {
			_computed.add(node.getBusinessObject());
			List<DefaultTreeUINode> result = new ArrayList<>();
			for (Object child : _children.getOrDefault(node.getBusinessObject(), List.of())) {
				result.add(createNode(node.getModel(), node, child));
			}
			return result;
		}

		@Override
		public boolean isFinite() {
			return true;
		}
	}

}
