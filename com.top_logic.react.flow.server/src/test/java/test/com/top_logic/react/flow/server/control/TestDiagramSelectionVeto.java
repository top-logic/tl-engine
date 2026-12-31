/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.react.flow.server.control;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.AssertionFailedError;
import junit.framework.TestCase;

import test.com.top_logic.layout.view.model.DeletableItem;

import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.overlay.ContextMenuTarget;
import com.top_logic.layout.react.control.overlay.ContextMenuTargetSink;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.protocol.PatchEvent;
import com.top_logic.layout.react.protocol.SSEEvent;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.StateHandler;
import com.top_logic.react.flow.control.DiagramScope;
import com.top_logic.react.flow.data.Box;
import com.top_logic.react.flow.data.ClickTarget;
import com.top_logic.react.flow.data.Diagram;
import com.top_logic.react.flow.data.SelectableBox;
import com.top_logic.react.flow.data.Text;
import com.top_logic.react.flow.data.VerticalLayout;
import com.top_logic.react.flow.data.Widget;
import com.top_logic.react.flow.operations.SelectionUtil;
import com.top_logic.react.flow.operations.WidgetTraversal;
import com.top_logic.react.flow.server.control.DiagramSelectionBinding;
import com.top_logic.react.flow.server.control.FlowDiagramControl;
import com.top_logic.util.error.TopLogicException;

import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonWriter;

/**
 * Tests that a selection made in a {@link FlowDiagramControl} that the selection channel refuses
 * leaves the diagram selecting - on the server and in the client - what it selected before.
 *
 * <p>
 * The refusal is the unsaved changes of a form bound to the channel, reaching the diagram as a
 * {@link ChannelVetoException} from writing the channel through its
 * {@link DiagramSelectionBinding}.
 * </p>
 *
 * <p>
 * The same holds for leaving no element selected in a diagram whose empty area stands for an
 * object: the channel receives that object, and a refusal restores the selection as for a node.
 * </p>
 */
public class TestDiagramSelectionVeto extends TestCase {

	/** A node of the diagram under test, the one selected before the refused change. */
	private static final String NODE_A = "a";

	/** Another node of the diagram under test, the one the refused change selects. */
	private static final String NODE_B = "b";

	/** The object the empty area of the diagram under test stands for, when it stands for one. */
	private static final String DISPLAYED_OBJECT = "displayed";

	/** Prefix of the CSS class of the click target in a node. */
	private static final String BUTTON = "button-";

	/** The clicked elements, each with the value of the channel at that time. */
	private final List<String> _clicks = new ArrayList<>();

	private CapturingQueue _queue;

	private ReactContext _context;

	private ViewChannel _channel;

	/** The unsaved changes the channel refuses a change with while they are dirty. */
	private UnsavedChanges _unsavedChanges;

	/** How often the channel was asked whether it accepts a change. */
	private int _vetoChecks;

	/** What the diagram told the context menu around it, in order. */
	private List<ContextMenuTarget> _menuTargets;

	private DiagramControl _control;

	private DiagramSelectionBinding _binding;

	/** The object the empty area of the diagram stands for, <code>null</code> for none. */
	private Object _emptyAreaSelection;

	/** The client's copy of the displayed diagram. */
	private Client _client;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		_queue = new CapturingQueue();
		_menuTargets = new ArrayList<>();
		_context =
			new DefaultViewContext(new DefaultReactContext("", "test", _queue, new ReactWindowRegistry("test")))
				.withScope(ContextMenuTargetSink.class, _menuTargets::add);
		_channel = new DefaultViewChannel("selection");
		_unsavedChanges = new UnsavedChanges();
		_channel.addVetoListener((sender, oldValue, newValue) -> {
			_vetoChecks++;
			return _unsavedChanges.isDirty() ? List.<StateHandler> of(_unsavedChanges) : List.<StateHandler> of();
		});
	}

	/**
	 * Tests that a click on another element the channel refuses keeps the element selected before,
	 * passes the veto on, and makes the client mark that element again.
	 */
	public void testRefusedSelectionIsRestored() throws IOException {
		display(diagram(false, NODE_A, NODE_B), NODE_A);

		_client.selectOnly(NODE_B);
		assertVetoed(_client.sendUpdate());

		assertEquals(Set.of(NODE_A), _control.getSelectedUserObjects());
		assertEquals("The channel keeps its value.", NODE_A, _channel.get());

		_client.applyServerPatches();
		assertEquals("The client marks the element selected before again.",
			Set.of(NODE_A), _client.marked());
		assertEquals(Set.of(NODE_A), _client.selection());
	}

	/**
	 * Tests that a click the channel refuses for good, without a question, is taken back as well.
	 */
	public void testFinallyRefusedSelectionIsRestored() throws IOException {
		display(diagram(false, NODE_A, NODE_B), NODE_A);
		_unsavedChanges.resolve();
		_channel.addVetoListener((sender, oldValue, newValue) -> {
			throw new IllegalStateException("Refused.");
		});

		_client.selectOnly(NODE_B);
		try {
			_client.sendUpdate().run();
			fail("The refusal is passed on.");
		} catch (IllegalStateException ex) {
			// Expected.
		}

		assertEquals(Set.of(NODE_A), _control.getSelectedUserObjects());
		assertEquals(NODE_A, _channel.get());
		_client.applyServerPatches();
		assertEquals(Set.of(NODE_A), _client.marked());
	}

	/**
	 * Tests that a click the channel accepts selects the clicked element and writes it.
	 */
	public void testAcceptedSelectionIsWritten() throws IOException {
		display(diagram(false, NODE_A, NODE_B), NODE_A);
		_unsavedChanges.resolve();

		_client.selectOnly(NODE_B);
		_client.sendUpdate().run();

		assertEquals(Set.of(NODE_B), _control.getSelectedUserObjects());
		assertEquals(NODE_B, _channel.get());
		assertEquals("The client already marks what it selected.", List.of(), _client.serverPatches());
	}

	/**
	 * Tests that a click with a modifier key the channel refuses is taken back as well.
	 */
	public void testRefusedIncrementalSelectionIsRestored() throws IOException {
		display(diagram(true, NODE_A, NODE_B), NODE_A);

		_client.addToSelection(NODE_B);
		assertVetoed(_client.sendUpdate());

		assertEquals(Set.of(NODE_A), _control.getSelectedUserObjects());
		assertEquals(NODE_A, _channel.get());

		_client.applyServerPatches();
		assertEquals(Set.of(NODE_A), _client.marked());
		assertEquals(Set.of(NODE_A), _client.selection());
	}

	/**
	 * Tests that clicking the refused element again asks again, and selects it once the unsaved
	 * changes are resolved.
	 */
	public void testClickingTheRefusedElementAgainAsksAgain() throws IOException {
		display(diagram(false, NODE_A, NODE_B), NODE_A);

		_client.selectOnly(NODE_B);
		assertVetoed(_client.sendUpdate());
		_client.applyServerPatches();
		int checks = _vetoChecks;

		_client.selectOnly(NODE_B);
		assertVetoed(_client.sendUpdate());
		assertEquals("The channel is asked again.", checks + 1, _vetoChecks);
		assertEquals(Set.of(NODE_A), _control.getSelectedUserObjects());
		_client.applyServerPatches();
		assertEquals(Set.of(NODE_A), _client.marked());

		_unsavedChanges.resolve();
		_client.selectOnly(NODE_B);
		_client.sendUpdate().run();

		assertEquals(Set.of(NODE_B), _control.getSelectedUserObjects());
		assertEquals(NODE_B, _channel.get());
	}

	/**
	 * Tests that opening a context menu asks nobody about unsaved changes: neither on an element
	 * outside the selection nor on the empty area it changes the selection, and the client is sent
	 * nothing.
	 */
	public void testContextMenuIsNotRefused() throws IOException {
		_emptyAreaSelection = DISPLAYED_OBJECT;
		display(diagram(false, NODE_A, NODE_B), NODE_A);
		int vetoChecks = _vetoChecks;

		_client.openContextMenu(NODE_B).run();
		_client.openContextMenu(null).run();

		assertEquals(List.of(ContextMenuTarget.only(NODE_B), new ContextMenuTarget(null, DISPLAYED_OBJECT)),
			_menuTargets);
		assertEquals("The channel is not asked.", vetoChecks, _vetoChecks);
		assertEquals(Set.of(NODE_A), _control.getSelectedUserObjects());
		assertEquals("The channel keeps its value.", NODE_A, _channel.get());
		assertEquals("The client keeps what it displays.", List.of(), _client.serverPatches());
	}

	/**
	 * Tests that a plain click on the empty area writes the object the empty area stands for.
	 */
	public void testEmptyAreaClickSelectsItsObject() throws IOException {
		_emptyAreaSelection = DISPLAYED_OBJECT;
		display(diagram(false, NODE_A, NODE_B), NODE_A);
		_unsavedChanges.resolve();

		_client.clickEmptyArea();
		_client.sendUpdate().run();

		assertEquals(DISPLAYED_OBJECT, _channel.get());
		assertEquals("No element is selected.", Set.of(), _control.getSelectedUserObjects());

		_client.applyServerPatches();
		assertEquals(Set.of(), _client.marked());
	}

	/**
	 * Tests that giving up the last selected element by a click with {@code Ctrl} writes the
	 * object the empty area stands for, too.
	 */
	public void testDeselectingTheLastElementSelectsTheEmptyAreaObject() throws IOException {
		_emptyAreaSelection = DISPLAYED_OBJECT;
		display(diagram(true, NODE_A, NODE_B), NODE_A);
		_unsavedChanges.resolve();

		_client.removeFromSelection(NODE_A);
		_client.sendUpdate().run();

		assertEquals(DISPLAYED_OBJECT, _channel.get());
	}

	/**
	 * Tests that the object the empty area stands for stays the value when the diagram is changed
	 * without touching the selection, and that selecting a node afterwards replaces it.
	 */
	public void testEmptyAreaObjectIsKeptAndReplaced() throws IOException {
		_emptyAreaSelection = DISPLAYED_OBJECT;
		display(diagram(false, NODE_A, NODE_B), NODE_A);
		_unsavedChanges.resolve();
		_client.clickEmptyArea();
		_client.sendUpdate().run();
		_client.applyServerPatches();

		_control.setModel(diagram(false, NODE_A, NODE_B), true);
		assertEquals("A refresh keeps the value.", DISPLAYED_OBJECT, _channel.get());
		_client = new Client(_control.storedDiagram());
		_queue.clear();

		_client.selectOnly(NODE_B);
		_client.sendUpdate().run();
		assertEquals(NODE_B, _channel.get());
	}

	/**
	 * Tests that the empty area clears the selection when it stands for no object - by
	 * configuration, or because the object it stands for is <code>null</code>.
	 */
	public void testEmptyAreaWithoutObjectClearsTheSelection() throws IOException {
		display(diagram(false, NODE_A, NODE_B), NODE_A);
		_unsavedChanges.resolve();

		_client.clickEmptyArea();
		_client.sendUpdate().run();
		assertNull(_channel.get());

		_client.applyServerPatches();
		_client.selectOnly(NODE_B);
		_client.sendUpdate().run();
		assertEquals(NODE_B, _channel.get());
	}

	/**
	 * Tests that a refresh dropping the selected element writes no value, also in a diagram whose
	 * empty area stands for an object: only the user's selection selects that object.
	 */
	public void testRefreshDroppingTheSelectionWritesNoValue() throws IOException {
		_emptyAreaSelection = DISPLAYED_OBJECT;
		display(diagram(false, NODE_A, NODE_B), NODE_A);
		_unsavedChanges.resolve();

		_control.setModel(diagram(false, NODE_B), true);

		assertNull(_channel.get());
	}

	/**
	 * Tests that a click on the empty area the channel refuses keeps the element selected before,
	 * in the control and in the client, and passes the veto on.
	 */
	public void testRefusedEmptyAreaClickIsRestored() throws IOException {
		_emptyAreaSelection = DISPLAYED_OBJECT;
		display(diagram(false, NODE_A, NODE_B), NODE_A);

		_client.clickEmptyArea();
		assertVetoed(_client.sendUpdate());

		assertEquals(Set.of(NODE_A), _control.getSelectedUserObjects());
		assertEquals("The channel keeps its value.", NODE_A, _channel.get());

		_client.applyServerPatches();
		assertEquals("The client marks the element selected before again.",
			Set.of(NODE_A), _client.marked());
		assertEquals(Set.of(NODE_A), _client.selection());
	}

	/**
	 * Tests that a click on a click target reports the selection it makes with the click, and that the
	 * handler finds the channel holding it.
	 */
	public void testClickSeesItsSelection() throws IOException {
		display(clickable(NODE_A, NODE_B), NODE_A);
		_unsavedChanges.resolve();

		_client.selectOnly(NODE_B);
		_client.click(BUTTON + NODE_B).run();

		assertEquals(List.of(NODE_B + " with " + NODE_B + " selected"), _clicks);
	}

	/**
	 * Tests that the handler does not run when the channel refuses the selection, and runs with the
	 * click after the changes are saved.
	 */
	public void testRefusedSelectionPreventsClick() throws IOException {
		display(clickable(NODE_A, NODE_B), NODE_A);

		_client.selectOnly(NODE_B);
		assertVetoed(_client.click(BUTTON + NODE_B));
		assertEquals(List.of(), _clicks);
		assertEquals(NODE_A, _channel.get());
		_client.applyServerPatches();
		assertEquals(Set.of(NODE_A), _client.marked());

		_unsavedChanges.resolve();
		_client.selectOnly(NODE_B);
		_client.click(BUTTON + NODE_B).run();
		assertEquals(List.of(NODE_B + " with " + NODE_B + " selected"), _clicks);
	}

	/**
	 * Tests that the click reaches the clicked element also when the selection made by it replaces the
	 * diagram.
	 */
	public void testSelectionReplacesTheDiagram() throws IOException {
		display(clickable(NODE_A, NODE_B), NODE_A);
		_unsavedChanges.resolve();
		_channel.addListener((sender, oldValue, newValue) -> _control.setModel(clickable(NODE_B), true));

		_client.selectOnly(NODE_B);
		_client.click(BUTTON + NODE_B).run();
		assertEquals(List.of(NODE_B + " with " + NODE_B + " selected"), _clicks);
	}

	/**
	 * Tests that a click whose selection asks about unsaved changes happens as a whole once they are
	 * discarded: the element is selected, and the handler runs once.
	 */
	public void testClickAfterDiscard() throws IOException {
		display(clickable(NODE_A, NODE_B), NODE_A);

		_client.selectOnly(NODE_B);
		ChannelVetoException veto = assertVetoed(_client.click(BUTTON + NODE_B));
		_client.applyServerPatches();
		assertEquals("The old selection while the question is open.", Set.of(NODE_A), _client.marked());
		discard(veto);

		assertEquals(List.of(NODE_B + " with " + NODE_B + " selected"), _clicks);
		assertEquals(NODE_B, _channel.get());
		_client.applyServerPatches();
		assertEquals(Set.of(NODE_B), _client.marked());
		assertEquals(Set.of(NODE_B), _client.selection());
	}

	/**
	 * Tests a double click so fast that the client has not learned yet that the selection of the first
	 * click was taken back: also the second one asks, and the answer settles the whole gesture.
	 */
	public void testDoubleClickBeforeTheSelectionIsTakenBack() throws IOException {
		for (String before : new String[] { NODE_A, null }) {
			_clicks.clear();
			display(clickable(NODE_A, NODE_B), before);
			_client.selectOnly(NODE_B);
			assertVetoed(_client.sendUpdate());

			_client.selectOnly(NODE_B);
			ChannelVetoException veto = assertVetoed(_client.click(BUTTON + NODE_B));
			assertEquals(List.of(), _clicks);
			assertEquals(before, _channel.get());
			_client.applyServerPatches();
			assertEquals(before == null ? Set.of() : Set.of(before), _client.marked());
			assertEquals(before == null ? Set.of() : Set.of(before), _client.selection());

			discard(veto);
			assertEquals(List.of(NODE_B + " with " + NODE_B + " selected"), _clicks);
			assertEquals(NODE_B, _channel.get());
			_client.applyServerPatches();
			assertEquals(Set.of(NODE_B), _client.marked());
			assertEquals(Set.of(NODE_B), _client.selection());
			_binding.dispose();
		}
	}

	/**
	 * Tests that client and server agree if the second click is accepted before the client has learned
	 * that the selection of the first one was taken back.
	 */
	public void testAcceptedBeforeTheSelectionIsTakenBack() throws IOException {
		for (String before : new String[] { NODE_A, null }) {
			display(diagram(false, NODE_A, NODE_B), before);
			_client.selectOnly(NODE_B);
			assertVetoed(_client.sendUpdate());

			_unsavedChanges.resolve();
			_client.selectOnly(NODE_B);
			_client.sendUpdate().run();

			assertEquals(NODE_B, _channel.get());
			_client.applyServerPatches();
			assertEquals(Set.of(NODE_B), _client.marked());
			assertEquals(Set.of(NODE_B), _client.selection());
			assertEquals(Set.of(NODE_B), new Client(_control.storedDiagram()).marked());
			_binding.dispose();
		}
	}

	/** Tests that of two elements of the same object, the clicked one is selected after the answer. */
	public void testEqualElements() throws IOException {
		Diagram diagram = diagram(false, NODE_A, NODE_B, "c");
		((VerticalLayout) diagram.getRoot()).getContents().get(2).setUserObject(NODE_B);
		display(diagram, NODE_A);

		_client.selectOnly("c");
		discard(assertVetoed(_client.sendUpdate()));

		assertEquals(NODE_B, _channel.get());
		_client.applyServerPatches();
		assertEquals(Set.of("c"), _client.marked());
		assertEquals(Set.of("c"), _client.selection());
	}

	/** Tests that an element added to the selection is added after the answer. */
	public void testAddedElementAfterDiscard() throws IOException {
		display(diagram(true, NODE_A, NODE_B), NODE_A);

		_client.addToSelection(NODE_B);
		discard(assertVetoed(_client.sendUpdate()));

		assertEquals(Set.of(NODE_A, NODE_B), _channel.get());
		_client.applyServerPatches();
		assertEquals(Set.of(NODE_A, NODE_B), _client.marked());
	}

	/**
	 * Tests that the answer finds the clicked object in a diagram drawn anew meanwhile, e.g. because
	 * the user has saved the changes, and gives the click up if it is not displayed any more.
	 */
	public void testDiagramReplacedMeanwhile() throws IOException {
		display(clickable(NODE_A, NODE_B), NODE_A);
		_client.selectOnly(NODE_B);
		ChannelVetoException veto = assertVetoed(_client.click(BUTTON + NODE_B));
		_control.setModel(clickable(NODE_A, NODE_B), true);
		discard(veto);
		assertEquals(NODE_B, _channel.get());
		assertEquals(Set.of(NODE_B), new Client(_control.storedDiagram()).marked());
		assertEquals(List.of(NODE_B + " with " + NODE_B + " selected"), _clicks);

		_clicks.clear();
		_binding.dispose();
		display(clickable(NODE_A, NODE_B), NODE_A);
		_client.selectOnly(NODE_B);
		veto = assertVetoed(_client.click(BUTTON + NODE_B));
		_control.setModel(clickable(NODE_A), true);
		discard(veto);
		assertEquals(NODE_A, _channel.get());
		assertEquals(List.of(), _clicks);
	}

	/** Tests that a click on an element of an object deleted meanwhile tells so, and does nothing else. */
	public void testObjectDeletedMeanwhile() throws IOException {
		for (boolean argument : new boolean[] { false, true }) {
			DeletableItem deleted = new DeletableItem(NODE_B);
			Diagram diagram = clickable(NODE_A, NODE_B);
			Box node = ((VerticalLayout) diagram.getRoot()).getContents().get(1);
			if (argument) {
				((ClickTarget) ((SelectableBox) node).getContent()).setArguments(Map.of("argument", List.of(deleted)));
			} else {
				node.setUserObject(deleted);
			}
			display(diagram, NODE_A);

			_client.selectOnly(NODE_B);
			ChannelVetoException veto = assertVetoed(_client.click(BUTTON + NODE_B));
			deleted.markDeleted();
			try {
				discard(veto);
				fail("The object is deleted.");
			} catch (TopLogicException ex) {
				assertEquals(I18NConstants.ERROR_OBJECT_DELETED_MEANWHILE, ex.getErrorKey());
			}
			assertEquals(NODE_A, _channel.get());
			assertEquals(List.of(), _clicks);
			_binding.dispose();
		}
	}

	/** A diagram whose nodes contain a click target each, reporting to {@link #_clicks}. */
	private Diagram clickable(String... userObjects) {
		Diagram result = diagram(false, userObjects);
		for (Box node : ((VerticalLayout) result.getRoot()).getContents()) {
			Object userObject = node.getUserObject();
			((SelectableBox) node).setContent(ClickTarget.create()
				.setContent(Text.create())
				.setCssClass(BUTTON + userObject)
				.setUserObject(userObject)
				.setClickHandler((target, buttons) -> _clicks
					.add(target.getUserObject() + " with " + _channel.get() + " selected")));
		}
		return result;
	}

	@Override
	protected void tearDown() throws Exception {
		if (_binding != null) {
			_binding.dispose();
		}

		super.tearDown();
	}

	/**
	 * Displays the given diagram bound to the channel, with the node carrying the given user object
	 * selected, and gives the client its copy of it.
	 */
	private void display(Diagram diagram, String selected) throws IOException {
		_control = new DiagramControl(_context, diagram);
		_binding = new DiagramSelectionBinding(_control, _channel, () -> _emptyAreaSelection);
		_channel.set(selected);
		_unsavedChanges.makeDirty();

		_control.write(new TagWriter());
		_client = new Client(_control.storedDiagram());
		_queue.clear();
	}

	/** Asserts that the given update is refused with a {@link ChannelVetoException}, and returns it. */
	private static ChannelVetoException assertVetoed(Update update) throws IOException {
		try {
			update.run();
		} catch (ChannelVetoException ex) {
			// Expected: the command invoker asks the user about the unsaved changes.
			return ex;
		}
		throw new AssertionFailedError("The channel refuses the selection.");
	}

	/** Goes on after the user has answered the question of the given veto with "Discard". */
	private void discard(ChannelVetoException veto) {
		_unsavedChanges.executeDiscard();
		veto.getContinuation().run();
	}

	/**
	 * A diagram of one selectable node per given user object, each node also carrying it as its CSS
	 * class, so that the client can tell the nodes apart.
	 */
	private static Diagram diagram(boolean multiSelect, String... userObjects) {
		VerticalLayout root = VerticalLayout.create();
		for (String userObject : userObjects) {
			root.addContent(SelectableBox.create()
				.setContent(Text.create().setValue(userObject))
				.setCssClass(userObject)
				.setUserObject(userObject));
		}
		return Diagram.create().setRoot(root).setMultiSelect(multiSelect);
	}

	/** An update the client sends to the control. */
	private interface Update {

		/** Sends the update. */
		void run() throws IOException;
	}

	/**
	 * The client's side of the shared diagram: it changes its own copy, sends the changes as a
	 * msgbuf patch, and applies the patches the control sends back.
	 */
	private class Client {

		private final DiagramScope _scope = new DiagramScope(2, 1);

		private final Diagram _diagram;

		/**
		 * Creates a {@link Client} mounted on the given serialized diagram.
		 */
		Client(String diagramJson) throws IOException {
			_diagram = Diagram.readDiagram(_scope, new JsonReader(new StringR(diagramJson)));
		}

		/** Selects only the node drawn with the given CSS class, as a plain click does. */
		void selectOnly(String cssClass) {
			_diagram.setIncrementalSelection(false);
			for (Widget selected : _diagram.getSelection()) {
				SelectionUtil.setSelected(selected, false);
			}
			Widget node = node(cssClass);
			_diagram.setSelection(Collections.singletonList(node));
			SelectionUtil.setSelected(node, true);
		}

		/** Clears the selection, as a plain click on the empty area does. */
		void clickEmptyArea() {
			_diagram.setIncrementalSelection(false);
			for (Widget selected : _diagram.getSelection()) {
				SelectionUtil.setSelected(selected, false);
			}
			_diagram.setSelection(Collections.emptyList());
		}

		/**
		 * Takes the node drawn with the given CSS class out of the selection, as a click with
		 * {@code Ctrl} on a selected node does.
		 */
		void removeFromSelection(String cssClass) {
			_diagram.setIncrementalSelection(true);
			Widget node = node(cssClass);
			_diagram.getSelection().remove(node);
			SelectionUtil.setSelected(node, false);
		}

		/** Adds the node drawn with the given CSS class to the selection, as a modifier click does. */
		void addToSelection(String cssClass) {
			_diagram.setIncrementalSelection(true);
			Widget node = node(cssClass);
			_diagram.getSelection().add(node);
			SelectionUtil.setSelected(node, true);
		}

		/** The update carrying the changes made so far. */
		Update sendUpdate() throws IOException {
			StringW patch = new StringW();
			_scope.createPatch(new JsonWriter(patch));
			Map<String, Object> args = Map.of(FlowDiagramControl.ARG_PATCH, patch.toString());
			return () -> _control.handleUpdate(_context, args);
		}

		/** The click on the element drawn with the given CSS class, carrying the changes made so far. */
		Update click(String cssClass) throws IOException {
			StringW patch = new StringW();
			_scope.createPatch(new JsonWriter(patch));
			Map<String, Object> args = Map.of(
				FlowDiagramControl.ARG_NODE_ID, Integer.valueOf(_scope.id(node(cssClass))),
				FlowDiagramControl.ARG_MOUSE_BUTTONS, List.of("LEFT"),
				FlowDiagramControl.ARG_PATCH, patch.toString());
			return () -> _control.handleClick(_context, args);
		}

		/**
		 * The report that a context menu opens on the node drawn with the given CSS class, or on
		 * the empty area for <code>null</code>.
		 */
		Update openContextMenu(String cssClass) {
			Map<String, Object> args = cssClass == null
				? Map.of()
				: Map.of(FlowDiagramControl.ARG_NODE_ID, Integer.valueOf(_scope.id(node(cssClass))));
			return () -> _control.handleContextMenu(_context, args);
		}

		/** The diagram patches the control sent since the client last received them. */
		List<String> serverPatches() throws IOException {
			List<String> result = new ArrayList<>();
			for (SSEEvent event : _queue.events()) {
				if (event instanceof PatchEvent patch && _control.getID().equals(patch.getControlId())) {
					JsonReader json = new JsonReader(new StringR(patch.getPatch()));
					json.beginObject();
					while (json.hasNext()) {
						if (DiagramControl.DIAGRAM_PATCH_STATE.equals(json.nextName())) {
							result.add(json.nextString());
						} else {
							json.skipValue();
						}
					}
					json.endObject();
				}
			}
			return result;
		}

		/** Applies the diagram patches the control sent to the client's copy. */
		void applyServerPatches() throws IOException {
			for (String patch : serverPatches()) {
				_scope.applyChanges(new JsonReader(new StringR(patch)));
			}
			_queue.clear();
		}

		/** The CSS classes of the nodes the client marks as selected. */
		Set<String> marked() {
			Set<String> result = new LinkedHashSet<>();
			WidgetTraversal.visitAll(_diagram, widget -> {
				if (SelectionUtil.isSelected(widget)) {
					result.add(widget.getCssClass());
				}
			});
			return result;
		}

		/** The CSS classes of the nodes in the client's selection. */
		Set<String> selection() {
			Set<String> result = new LinkedHashSet<>();
			for (Widget widget : _diagram.getSelection()) {
				result.add(widget.getCssClass());
			}
			return result;
		}

		private Widget node(String cssClass) {
			List<Widget> found = new ArrayList<>();
			WidgetTraversal.visitAll(_diagram, widget -> {
				if (found.isEmpty() && cssClass.equals(widget.getCssClass())) {
					found.add(widget);
				}
			});
			assertFalse("No node for '" + cssClass + "' in the served diagram.", found.isEmpty());
			return found.get(0);
		}
	}

	/**
	 * Unsaved changes of a form bound to the channel.
	 */
	private static class UnsavedChanges implements StateHandler {

		private boolean _dirty;

		/** Makes the changes unsaved, so that they block a change of the channel. */
		void makeDirty() {
			_dirty = true;
		}

		/** Resolves the changes, so that they block nothing any more. */
		void resolve() {
			_dirty = false;
		}

		@Override
		public boolean isDirty() {
			return _dirty;
		}

		@Override
		public boolean hasErrors() {
			return false;
		}

		@Override
		public void executeSave() {
			resolve();
		}

		@Override
		public void executeDiscard() {
			resolve();
		}

		@Override
		public String getDescription() {
			return "unsaved changes";
		}
	}

	/**
	 * An {@link SSEUpdateQueue} keeping the events it is handed, as the client receives them.
	 */
	private static class CapturingQueue extends SSEUpdateQueue {

		private final List<SSEEvent> _events = new ArrayList<>();

		@Override
		public void enqueue(SSEEvent event) {
			_events.add(event);
		}

		/** The events handed over since the last {@link #clear()}. */
		List<SSEEvent> events() {
			return _events;
		}

		/** Forgets the events handed over so far. */
		void clear() {
			_events.clear();
		}
	}

	/**
	 * A {@link FlowDiagramControl} whose serialization the test reads, as the client receives it.
	 */
	private static class DiagramControl extends FlowDiagramControl {

		/** State key the serialized diagram is written to. */
		static final String DIAGRAM_STATE = "diagram";

		/** State key the client reads a patch of the diagram from. */
		static final String DIAGRAM_PATCH_STATE = "diagramPatch";

		/**
		 * Creates a {@link DiagramControl}.
		 */
		DiagramControl(ReactContext context, Diagram diagram) {
			super(context, diagram);
		}

		/** The serialized diagram the control's state holds. */
		String storedDiagram() {
			return (String) getState(DIAGRAM_STATE);
		}
	}

}
