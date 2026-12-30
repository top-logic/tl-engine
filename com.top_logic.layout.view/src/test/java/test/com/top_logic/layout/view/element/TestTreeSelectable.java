/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import junit.framework.Test;

import test.com.top_logic.layout.view.command.ArgumentsProbe;

import com.top_logic.basic.json.JSON;
import com.top_logic.layout.react.control.tree.ActivateNodeArguments;
import com.top_logic.layout.react.control.tree.CollapseNodeArguments;
import com.top_logic.layout.react.control.tree.ExpandNodeArguments;
import com.top_logic.layout.react.control.tree.ReactTreeControl;
import com.top_logic.layout.react.control.tree.SelectNodeArguments;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.element.TreeElement;

/**
 * Tests the {@link TreeElement.Config#getSelectable() condition} which nodes of a {@code <tree>} can
 * be selected: a locked node is neither selected nor activated, and the selection follows the data
 * and the inputs the condition reads, with and without a selection channel.
 *
 * <p>
 * In the tree of names, {@link #A} holds {@link #A1} and {@link #A2}, beside {@link #B}. The tree of
 * objects shows the project of the test model with its steps.
 * </p>
 */
public class TestTreeSelectable extends AbstractSelectableTest {

	private static final String A = "a";

	private static final String A1 = "a1";

	private static final String A2 = "a2";

	private static final String B = "b";

	private static final String MULTI = "selection-mode=\"multi\"";

	private static final String BOUND = "selection=\"selected\"";

	private static final String NAMES = """
		<view>
			<tree node-as="item" root='"root"' %s>
				<inputs>
					<input channel="locked"/>
				</inputs>
				<children>if($item == "root", ["a", "b"], if($item == "a", ["a1", "a2"], []))</children>
				<selectable>$item != $locked</selectable>
				<on-activate class="COMMAND"><action class="PROBE"/></on-activate>
			</tree>
		</view>
		""".replace("COMMAND", GenericViewCommand.class.getName()).replace("PROBE", ArgumentsProbe.class.getName());

	private static final String OBJECTS = """
		<view>
			<tree root="$project" %s>
				<inputs>
					<input channel="project"/>
				</inputs>
				<children>if($node.instanceOf(`PROJECT`), $node.get(`PROJECT#STEPS`), [])</children>
				<selectable>$node.get(`STEP#NAME`) != "closed"</selectable>
			</tree>
		</view>
		""".replace("PROJECT", qualified(PROJECT)).replace("STEPS", STEPS).replace("STEP", qualified(STEP))
		.replace("NAME", NAME);

	/** A locked node is neither selected nor activated, and leaves the selection as it is. */
	public void testLockedNode() throws Exception {
		_locked.set(B);
		for (String mode : List.of("", MULTI)) {
			ReactTreeControl tree = attached(NAMES, BOUND + " " + mode);
			assertEquals(List.of(3), lockedNodes(tree));
			select(tree, 0);
			assertEquals(A, _selected.get());

			select(tree, 3);
			assertEquals("A click leaves the selection.", A, _selected.get());
			activate(tree, 3);
			assertEquals(A, _selected.get());
			assertEquals(List.of(), ArgumentsProbe.SEEN);

			activate(tree, 1);
			assertEquals(A1, _selected.get());
			assertEquals(1, ArgumentsProbe.SEEN.size());
			ArgumentsProbe.reset();
			_selected.set(null);
			dispose(tree);
		}
	}

	/** A locked node is opened and closed as any other. */
	public void testLockedNodeOpens() throws Exception {
		_locked.set(A);
		ReactTreeControl tree = attached(NAMES, BOUND);
		tree.executeClientCommand(ReactTreeControl.COLLAPSE_COMMAND,
			Map.of(CollapseNodeArguments.NODE_ID, nodeId(tree, 0)));
		assertEquals(2, nodes(tree).size());
		tree.executeClientCommand(ReactTreeControl.EXPAND_COMMAND,
			Map.of(ExpandNodeArguments.NODE_ID, nodeId(tree, 0)));
		assertEquals(4, nodes(tree).size());
	}

	/** A value on the channel loses exactly the locked objects. */
	public void testChannelReduced() throws Exception {
		_locked.set(A);
		_selected.set(Set.of(A, B, FOREIGN));
		ReactTreeControl tree = attached(NAMES, BOUND + " " + MULTI);
		assertEquals("The value the tree starts with.", Set.of(B, FOREIGN), _selected.get());
		assertEquals(List.of(3), selectedNodes(tree));

		_selected.set(Set.of(A, A1, FOREIGN));
		assertEquals("A value written later.", Set.of(A1, FOREIGN), _selected.get());
		assertEquals(List.of(1), selectedNodes(tree));
		dispose(tree);

		_selected.set(null);
		tree = attached(NAMES, BOUND);
		_selected.set(A);
		assertNull(_selected.get());
		_selected.set(FOREIGN);
		assertEquals("An object of another display stays.", FOREIGN, _selected.get());
	}

	/** An input locks and unlocks nodes; no other node is selected in the place of a locked one. */
	public void testInputChange() throws Exception {
		ReactTreeControl tree = attached(NAMES, BOUND);
		select(tree, 1);
		_locked.set(B);
		assertEquals("Another node is locked.", A1, _selected.get());
		assertEquals(List.of(1), selectedNodes(tree));

		_locked.set(A1);
		assertNull(_selected.get());
		assertEquals(List.of(), selectedNodes(tree));
		assertEquals(List.of(1), lockedNodes(tree));

		select(tree, 3);
		assertEquals("The node is unlocked.", B, _selected.get());
	}

	/** An input written between building and displaying the tree locks a node of the same tree. */
	public void testInputChangedBeforeDisplay() throws Exception {
		for (String channel : List.of(BOUND, "")) {
			ReactTreeControl tree = (ReactTreeControl) createdControl(NAMES.formatted(channel));
			select(tree, 0);
			_locked.set(A);
			tree.attach();
			assertEquals(List.of(0), lockedNodes(tree));
			assertEquals(List.of(), selectedNodes(tree));
			assertNull(_selected.get());
			dispose(tree);
			_locked.set(null);
		}
	}

	/** The children follow an input written between building and displaying the tree. */
	public void testChildrenFollowInputChangedBeforeDisplay() throws Exception {
		ReactTreeControl tree = (ReactTreeControl) createdControl("""
			<view>
				<tree inputs="locked" root='"root"'>
					<children>if($node == "root", ["a", "b"].filter(x -> $x != $locked), [])</children>
				</tree>
			</view>
			""");
		_locked.set(A);
		tree.attach();
		assertEquals(1, nodes(tree).size());
	}

	/** An input change takes only the locked node out of several, and keeps foreign objects. */
	public void testInputChangeMulti() throws Exception {
		_selected.set(Set.of(A1, A2, FOREIGN));
		ReactTreeControl tree = attached(NAMES, BOUND + " " + MULTI);
		_locked.set(A1);
		assertEquals(Set.of(A2, FOREIGN), _selected.get());
		assertEquals(List.of(2), selectedNodes(tree));
	}

	/** A change of the displayed object locks its node. */
	public void testDataChange() throws Exception {
		ReactTreeControl tree = attached(OBJECTS, BOUND);
		select(tree, 0);
		renameStep(_second, "closed");
		assertEquals("Another node is locked.", _first, _selected.get());
		assertEquals(List.of(1), lockedNodes(tree));

		renameStep(_first, "closed");
		assertNull(_selected.get());
		assertEquals(List.of(), selectedNodes(tree));
		assertEquals(List.of(0, 1), lockedNodes(tree));

		renameStep(_first, "open");
		select(tree, 0);
		assertEquals(_first, _selected.get());
	}

	/** A change of the data takes only the locked object off a channel naming foreign objects. */
	public void testDataChangeKeepsForeignObjects() throws Exception {
		_selected.set(Set.of(_first, _second, FOREIGN));
		ReactTreeControl tree = attached(OBJECTS, BOUND + " " + MULTI);
		assertEquals(List.of(0, 1), selectedNodes(tree));
		renameStep(_first, "closed");
		assertEquals(Set.of(_second, FOREIGN), _selected.get());
		assertEquals(List.of(1), selectedNodes(tree));
	}

	/** A selected node that vanishes is not replaced by a locked one. */
	public void testVanishedNodeBesideLocked() throws Exception {
		ReactTreeControl tree = attached(OBJECTS, BOUND);
		renameStep(_second, "closed");
		select(tree, 0);
		setSteps(List.of(_second));
		assertNull(_selected.get());
		assertEquals(List.of(), selectedNodes(tree));
	}

	/** Without a selection channel, a node that becomes locked leaves the selection as well. */
	public void testWithoutChannel() throws Exception {
		for (String mode : List.of("", MULTI)) {
			renameStep(_first, "open");
			ReactTreeControl tree = attached(OBJECTS, mode);
			select(tree, 0);
			renameStep(_second, "renamed");
			assertEquals(List.of(0), selectedNodes(tree));
			renameStep(_first, "closed");
			assertEquals(List.of(), selectedNodes(tree));
			renameStep(_first, "open");
			assertEquals("An unlocked node is not selected by itself.", List.of(), selectedNodes(tree));
			dispose(tree);
		}
	}

	private static void select(ReactTreeControl tree, int index) throws Exception {
		tree.executeClientCommand(ReactTreeControl.SELECT_COMMAND,
			Map.of(SelectNodeArguments.NODE_ID, nodeId(tree, index)));
	}

	private static void activate(ReactTreeControl tree, int index) throws Exception {
		tree.executeClientCommand(ReactTreeControl.ACTIVATE_COMMAND,
			Map.of(ActivateNodeArguments.NODE_ID, nodeId(tree, index)));
	}

	private ReactTreeControl attached(String view, String attributes) throws Exception {
		return (ReactTreeControl) attachedControl(view.formatted(attributes));
	}

	private static String nodeId(ReactTreeControl tree, int index) throws Exception {
		return (String) nodes(tree).get(index).get(ReactTreeControl.NODE_ID);
	}

	/** The indices of the nodes the client shows as locked. */
	private static List<Integer> lockedNodes(ReactTreeControl tree) throws Exception {
		return marked(tree, ReactTreeControl.NODE_LOCKED);
	}

	/**
	 * The indices of the nodes the client shows as selected.
	 *
	 * @implNote The key is restated here because {@link ReactTreeControl} keeps it private.
	 */
	private static List<Integer> selectedNodes(ReactTreeControl tree) throws Exception {
		return marked(tree, "selected");
	}

	private static List<Integer> marked(ReactTreeControl tree, String key) throws Exception {
		List<Map<?, ?>> nodes = nodes(tree);
		return IntStream.range(0, nodes.size())
			.filter(index -> Boolean.TRUE.equals(nodes.get(index).get(key))).boxed().toList();
	}

	@SuppressWarnings("unchecked")
	private static List<Map<?, ?>> nodes(ReactTreeControl tree) throws Exception {
		return (List<Map<?, ?>>) ((Map<?, ?>) JSON.fromString(tree.stateAsJSON())).get(ReactTreeControl.NODES);
	}

	/** The test suite. */
	public static Test suite() {
		return selectableSuite(TestTreeSelectable.class);
	}

}
