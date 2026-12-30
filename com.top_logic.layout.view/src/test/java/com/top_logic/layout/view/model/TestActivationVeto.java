/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.ModuleLicenceTestSetup;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.layout.ActivateItemArguments;
import com.top_logic.layout.react.control.layout.ItemAction;
import com.top_logic.layout.react.control.layout.ItemActivation;
import com.top_logic.layout.react.control.layout.ReactGridControl;
import com.top_logic.layout.react.control.layout.ReactLayoutControl;
import com.top_logic.layout.react.control.layout.ReactStackControl.StackGap;
import com.top_logic.layout.react.control.table.ActivateRowArguments;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.control.tree.ActivateNodeArguments;
import com.top_logic.layout.react.control.tree.ReactTreeControl;
import com.top_logic.layout.tree.model.AbstractMutableTLTreeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel.DefaultTreeUINode;
import com.top_logic.layout.tree.model.TreeBuilder;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.channel.VetoFixture;
import com.top_logic.mig.html.DefaultSingleSelectionModel;
import com.top_logic.mig.html.SelectionModelOwner;
import com.top_logic.table.Column;
import com.top_logic.table.impl.DefaultColumn;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.ListRowSource;

/**
 * Tests opening a row, a tree node and an item of a list while selecting it asks about unsaved
 * input: it is opened once the user has discarded or saved the input, and neither selected nor
 * opened if the user keeps it.
 */
public class TestActivationVeto extends TestCase {

	private static final String A = "a";

	private static final String B = "b";

	private static final String C = "c";

	private static final String ROOT = "root";

	private VetoFixture _window;

	private ViewChannel _selection;

	/** What was opened, each with the selection at that time. */
	private List<String> _opened;

	/** The objects the tested control displays. */
	private List<String> _objects;

	/** Sends the commands of a control for one of its objects. */
	private record Gestures(ReactControl control, String select, String open, String key,
			Function<Object, String> idOf, Runnable update) {

		void click(Object object) {
			control.executeCommand(select, Map.of(key, idOf.apply(object)));
		}

		void open(Object object) {
			control.executeCommand(open, Map.of(key, idOf.apply(object)));
		}
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		reset();
	}

	private void reset() {
		_window = new VetoFixture();
		_selection = _window.channel("selection", A);
		_opened = new ArrayList<>();
		_objects = new ArrayList<>(List.of(A, B, C));
	}

	/** Opening a row of a table. */
	public void testTable() {
		check(this::table);
	}

	/** Opening a node of a tree. */
	public void testTree() {
		check(this::tree);
	}

	/** Opening an item of a list of objects. */
	public void testItems() {
		check(this::items);
	}

	private void check(Supplier<Gestures> control) {
		checkCancel(control.get());
		reset();
		checkDiscard(control.get());
		reset();
		checkRefusal(control.get());
		reset();
		checkDoubleClick(control.get());
		reset();
		checkGone(control.get());
	}

	private void checkCancel(Gestures control) {
		control.open(B);
		assertTrue("The user is asked.", _window.dialogs.isOpen());
		assertEquals(List.of(), _opened);

		_window.dialogs.cancel();
		assertEquals("Not opened.", List.of(), _opened);
		assertEquals("Not selected.", A, _selection.get());
		assertFalse(_window.dialogs.isOpen());
	}

	private void checkDiscard(Gestures control) {
		control.open(B);
		_window.dialogs.discard();

		assertEquals("Opened once, with the row being selected.", List.of("b while b"), _opened);
		assertEquals(B, _selection.get());
		assertFalse(_window.dialogs.isOpen());
	}

	private void checkRefusal(Gestures control) {
		_window.refuseFinally = true;
		try {
			control.open(B);
			fail("The refusal is the failure of the command.");
		} catch (VetoFixture.Refused ex) {
			// Expected.
		}
		assertEquals(List.of(), _opened);
		assertEquals(A, _selection.get());
	}

	/**
	 * The clicks of a double click select before it opens: the user is asked once about all of it.
	 */
	private void checkDoubleClick(Gestures control) {
		doubleClick(control);
		_window.dialogs.cancel();
		assertFalse("One answer settles the double click.", _window.dialogs.isOpen());
		assertEquals(List.of(), _opened);
		assertEquals(A, _selection.get());

		doubleClick(control);
		_window.dialogs.discard();
		assertFalse("One answer settles the double click.", _window.dialogs.isOpen());
		assertEquals(List.of("b while b"), _opened);
		assertEquals(B, _selection.get());
	}

	/** What is no longer displayed when the user answers is not opened. */
	private void checkGone(Gestures control) {
		control.open(B);
		_objects.remove(B);
		control.update().run();
		_window.dialogs.discard();

		assertEquals(List.of(), _opened);
		assertEquals(A, _selection.get());
	}

	private static void doubleClick(Gestures control) {
		control.click(B);
		control.click(B);
		control.open(B);
	}

	private void opened(Object object) {
		_opened.add(object + " while " + _selection.get());
	}

	private Gestures table() {
		List<Column<String, ?>> columns =
			List.of(DefaultColumn.<String, String> builder("value", row -> row).build());
		ListRowSource<String> rows = new ListRowSource<>(new ArrayList<>(_objects), columns);
		TableViewControl<String> table =
			new TableViewControl<>(_window.context, DefaultTableView.create(columns, rows), false);
		new TableSelectionBinding(table, _selection);
		table.setActivationHandler(this::opened);
		return new Gestures(table, TableViewControl.CMD_SELECT, TableViewControl.CMD_ACTIVATE,
			ActivateRowArguments.ROW_ID, object -> table.rowIdAt(_objects.indexOf(object)),
			() -> {
				rows.setElements(new ArrayList<>(_objects));
				table.refreshData();
			});
	}

	private Gestures tree() {
		TreeBuilder<DefaultTreeUINode> builder = new TreeBuilder<>() {
			@Override
			public DefaultTreeUINode createNode(AbstractMutableTLTreeModel<DefaultTreeUINode> model,
					DefaultTreeUINode parent, Object userObject) {
				return new DefaultTreeUINode(model, parent, userObject);
			}

			@Override
			public List<DefaultTreeUINode> createChildList(DefaultTreeUINode node) {
				List<DefaultTreeUINode> children = new ArrayList<>();
				if (ROOT.equals(node.getBusinessObject())) {
					for (Object child : _objects) {
						children.add(createNode(node.getModel(), node, child));
					}
				}
				return children;
			}

			@Override
			public boolean isFinite() {
				return true;
			}
		};
		DefaultTreeUINodeModel model = new DefaultTreeUINodeModel(builder, ROOT);
		model.setExpanded(model.getRoot(), true);
		DefaultSingleSelectionModel<Object> selected =
			new DefaultSingleSelectionModel<>(SelectionModelOwner.NO_OWNER);
		ReactTreeControl tree = new ReactTreeControl(_window.context, model, selected,
			(context, node) -> new ReactTextControl(context, String.valueOf(node)));
		new TreeSelectionBinding(TreeSelectionDisplay.of(tree, selected), () -> model, NodeLocator.SEARCHING,
			_selection);
		tree.setActivationHandler(node -> opened(((DefaultTreeUINode) node).getBusinessObject()));
		return new Gestures(tree, ReactTreeControl.SELECT_COMMAND, ReactTreeControl.ACTIVATE_COMMAND,
			ActivateNodeArguments.NODE_ID, object -> tree.objectIdentities().idOf(object),
			() -> {
				model.getRoot().getChildren().stream().filter(node -> !_objects.contains(node.getBusinessObject()))
					.toList().forEach(node -> model.getRoot().removeChild(model.getRoot().getChildren().indexOf(node)));
				tree.updateVisibleState();
			});
	}

	private Gestures items() {
		ReactGridControl list = new ReactGridControl(_window.context, "10rem", null, StackGap.DEFAULT, List.of());
		Runnable update = () -> list.setItems(_objects.stream()
			.map(object -> new ReactLayoutControl.Item(object, new ReactTextControl(_window.context, object)))
			.toList());
		update.run();
		Consumer<Object> opened = this::opened;
		list.setActivation(new ItemActivation() {
			@Override
			public ItemAction action(Object item) {
				return new ItemAction("Open", false, null);
			}

			@Override
			public void activate(Object item) {
				opened.accept(item);
			}
		}, true);
		new ItemSelectionBinding(list, _selection);
		return new Gestures(list, ReactLayoutControl.CMD_SELECT_ITEM, ReactLayoutControl.CMD_ACTIVATE_ITEM,
			ActivateItemArguments.KEY, object -> list.objectIdentities().idOf(object), update);
	}

	/** Suite requiring the labels of the dialog and the types of the command arguments. */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestActivationVeto.class,
				ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE, TypeIndex.Module.INSTANCE));
	}

}
