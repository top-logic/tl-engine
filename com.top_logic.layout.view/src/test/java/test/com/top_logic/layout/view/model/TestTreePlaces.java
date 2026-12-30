/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import junit.framework.TestCase;

import com.top_logic.layout.tree.model.AbstractMutableTLTreeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel.DefaultTreeUINode;
import com.top_logic.layout.tree.model.TreeBuilder;
import com.top_logic.layout.view.model.ObservableTreeModel;
import com.top_logic.layout.view.model.TreePlaces;

/**
 * Tests {@link TreePlaces}: each node has a key of its own, and a key follows its object through
 * every change of the tree.
 *
 * <p>
 * Below the root are {@link #A}, {@link #B} and {@link #C}; {@link #X} is a child of {@link #A} and
 * of {@link #B}, {@link #Y} is a child of {@link #C} only.
 * </p>
 */
public class TestTreePlaces extends TestCase {

	private static final String ROOT = "root";

	private static final String A = "a";

	private static final String B = "b";

	private static final String C = "c";

	private static final String X = "x";

	private static final String X1 = "x1";

	private static final String Y = "y";

	private final Map<Object, List<Object>> _children = new HashMap<>();

	private DefaultTreeUINodeModel _tree;

	private TreePlaces _places;

	private final TreeBuilder<DefaultTreeUINode> _builder = new TreeBuilder<>() {
		@Override
		public DefaultTreeUINode createNode(AbstractMutableTLTreeModel<DefaultTreeUINode> model,
				DefaultTreeUINode parent, Object userObject) {
			return new DefaultTreeUINode(model, parent, userObject);
		}

		@Override
		public List<DefaultTreeUINode> createChildList(DefaultTreeUINode node) {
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
	};

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		children(ROOT, A, B, C);
		children(A, X);
		children(B, X);
		children(C, Y);
		children(X, X1);
		_tree = new DefaultTreeUINodeModel(_builder, ROOT);
		_places = new TreePlaces(() -> _tree);
	}

	/** The first node of an object is keyed by the object, a further one by a key of its own. */
	public void testKeyPerPlace() {
		Object first = key(A, X);
		Object second = key(B, X);

		assertEquals(X, first);
		assertFalse(first.equals(second));
		assertEquals(X, TreePlaces.object(second));
		assertEquals(List.of(first, second), _places.keysOf(X));
		assertSame(node(A, X), _places.node(first));
		assertSame(node(B, X), _places.node(second));
		assertEquals("Below two places of an object are two places as well.", 2,
			List.of(key(A, X, X1), key(B, X, X1)).stream().distinct().count());
		assertEquals(List.of(B, second), _places.ancestorKeys(node(B, X, X1)));
	}

	/** The key of an object that is displayed once is the object, wherever it moves. */
	public void testKeyOfSingleNodeFollowsMove() {
		assertEquals(Y, key(C, Y));

		children(C);
		children(A, X, Y);
		reconcile();

		assertEquals(Y, key(A, Y));
	}

	/** A key that is no object follows its object as well. */
	public void testKeyFollowsMove() {
		Object first = key(A, X);
		Object second = key(B, X);
		Object below = key(B, X, X1);
		key(C, Y);

		children(B);
		children(C, Y, X);
		reconcile();

		assertEquals(first, key(A, X));
		assertEquals(second, key(C, X));
		assertEquals("The nodes below move along.", below, key(C, X, X1));
	}

	/** Swapping the first and a further place does not swap the keys of those that stay. */
	public void testMovedNodeTakesNoKeyOfOneThatStays() {
		children(C, X);
		Object first = key(A, X);
		Object second = key(B, X);
		Object third = key(C, X);

		// The tree built anew asks for the moved node before the one that stays.
		children(ROOT, "z", B, C);
		children("z", X);
		rebuild();

		assertEquals(first, key("z", X));
		assertEquals(second, key(B, X));
		assertEquals(third, key(C, X));
	}

	/** Each place has its key again in a tree built anew, also below a node opened only later. */
	public void testKeysSurviveRebuild() {
		Object first = key(A, X);
		Object second = key(B, X);

		_tree = new DefaultTreeUINodeModel(_builder, ROOT);
		_tree.getRoot().getChildren();
		_places.update();
		_places.update();

		assertEquals("The place below the node that was not opened yet is known.", second, key(B, X));
		assertEquals(first, key(A, X));
	}

	/** The remaining node of an object keeps its key when the one keyed by the object is gone. */
	public void testRemainingNodeKeepsKey() {
		key(A, X);
		Object second = key(B, X);

		children(A);
		reconcile();
		assertEquals(second, key(B, X));
		assertNull("No row is keyed by the object.", _places.node(X));
		rebuild();
		assertEquals(second, key(B, X));

		children(B);
		children(C, X);
		reconcile();
		assertEquals("The only node of the object keeps its key when it moves.", second, key(C, X));
	}

	/** A key names no node once its object is gone. */
	public void testVanishedPlace() {
		key(A, X);
		Object second = key(B, X);

		children(B);
		reconcile();

		assertNull(_places.node(second));
		assertEquals(List.of(X), _places.keysOf(X));
	}

	/** An object taking the place of another one takes over its keys. */
	public void testReplacedObject() {
		Object first = key(A, X);
		Object second = key(B, X);
		assertEquals(X, first);

		children(A, "saved");
		children(B, "saved");
		ObservableTreeModel.reconcileSubtree(_tree.getRoot(), _builder);
		_places.update(object -> X.equals(object) ? "saved" : object);

		assertEquals("saved", key(A, "saved"));
		assertSame(second, key(B, "saved"));
		assertEquals("saved", TreePlaces.object(second));
		assertEquals(List.of(), _places.keysOf(X));
	}

	private void children(Object parent, Object... children) {
		_children.put(parent, List.of(children));
	}

	private void reconcile() {
		ObservableTreeModel.reconcileSubtree(_tree.getRoot(), _builder);
		_places.update(Function.identity());
	}

	private void rebuild() {
		_tree = new DefaultTreeUINodeModel(_builder, ROOT);
		_tree.getRoot().getChildren().forEach(DefaultTreeUINode::getChildren);
		_places.update();
	}

	private Object key(Object... path) {
		return _places.key(node(path));
	}

	private DefaultTreeUINode node(Object... path) {
		DefaultTreeUINode result = _tree.getRoot();
		for (Object object : path) {
			result = result.getChildren().stream()
				.filter(child -> child.getBusinessObject().equals(object)).findFirst().get();
		}
		return result;
	}

}
