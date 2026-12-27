/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.scripting;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.Part;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.react.control.InteractionWithoutSession;
import test.com.top_logic.layout.react.control.TextPart;
import test.com.top_logic.layout.react.control.upload.UploadRecording;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.mime.MimeTypesModule;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ForwardingReactContext;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.ReactCommand;
import com.top_logic.layout.react.control.ReactCommands;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.ScriptingModelKey;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.datagrid.ReactDataGridControl;
import com.top_logic.layout.react.control.datagrid.ReactDataGridControl.ColumnHeader;
import com.top_logic.layout.react.control.datagrid.ReactDataGridControl.Row;
import com.top_logic.layout.react.control.dnd.AcceptedKinds;
import com.top_logic.layout.react.control.dnd.DropCell;
import com.top_logic.layout.react.control.dnd.DropEvent;
import com.top_logic.layout.react.control.dnd.DropLocation;
import com.top_logic.layout.react.control.dnd.DropMode;
import com.top_logic.layout.react.control.dnd.DropPlaceArguments;
import com.top_logic.layout.react.control.dnd.DropPoint;
import com.top_logic.layout.react.control.dnd.DropTarget;
import com.top_logic.layout.react.control.dnd.DropUploadArguments;
import com.top_logic.layout.react.control.dnd.DropZone;
import com.top_logic.layout.react.control.dnd.FileDropEvent;
import com.top_logic.layout.react.control.dnd.FileDropOffer;
import com.top_logic.layout.react.control.form.ImageUploadArguments;
import com.top_logic.layout.react.control.form.ImageValues;
import com.top_logic.layout.react.control.form.ReactFileChipsControl;
import com.top_logic.layout.react.control.form.ReactImageFieldControl;
import com.top_logic.layout.react.control.layout.ReactPanelControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.overlay.MenuSelectItemArguments;
import com.top_logic.layout.react.control.overlay.ReactMenuControl;
import com.top_logic.layout.react.control.overlay.ReactMenuControl.MenuEntry;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.control.tree.ReactTreeControl;
import com.top_logic.layout.react.control.upload.FileChooserDisplay;
import com.top_logic.layout.react.control.upload.FileRequest;
import com.top_logic.layout.react.control.upload.FileRequestUploadArguments;
import com.top_logic.layout.react.control.upload.UploadArguments;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.react.control.upload.UploadedFile;
import com.top_logic.layout.react.scripting.ScriptRecorder;
import com.top_logic.layout.react.scripting.ScriptingAction;
import com.top_logic.layout.react.scripting.ScriptingNodeView;
import com.top_logic.layout.react.scripting.ScriptingSession;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.scripting.recorder.ref.ModelResolver;
import com.top_logic.layout.tree.model.AbstractMutableTLTreeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel;
import com.top_logic.layout.tree.model.DefaultTreeUINodeModel.DefaultTreeUINode;
import com.top_logic.layout.tree.model.TreeBuilder;
import com.top_logic.mig.html.DefaultMultiSelectionModel;
import com.top_logic.mig.html.SelectionModelOwner;
import com.top_logic.table.Column;
import com.top_logic.table.impl.DefaultColumn;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.ListRowSource;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests that uploads recorded in one session replay in a fresh one, whose controls and displayed
 * objects have other ids, with the files embedded in the script.
 */
public class TestUploadReplay extends TestCase {

	private static final String ROOT = "root";

	private static final String TODO = "todo";

	private static final String DONE = "done";

	private static final String NOW = "now";

	private static final String LATER = "later";

	private static final String PNG = "image/png";

	private static final String UMLAUTS = "Übergröße ß€.txt";

	/** The number of {@link Screen}s built, to give each one other ids. */
	private static int _screens;

	/** Takes files dropped onto an item or on the control as a whole. */
	private static final class FileTarget implements DropTarget {

		final List<FileDropEvent> _drops = new ArrayList<>();

		private final DropMode _mode;

		FileTarget(DropMode mode) {
			_mode = mode;
		}

		@Override
		public AcceptedKinds acceptedKinds() {
			return AcceptedKinds.of(List.of());
		}

		@Override
		public void onDrop(DropEvent event) {
			fail("No objects are dropped.");
		}

		@Override
		public List<FileDropOffer> fileDrops() {
			return List.of(new FileDropOffer(_mode, "*", true));
		}

		@Override
		public void onFileDrop(FileDropEvent event) {
			_drops.add(event);
		}

		DropLocation location() {
			assertEquals("One drop is applied.", 1, _drops.size());
			return _drops.get(0).location(_mode);
		}
	}

	/** A window displaying all kinds of controls that take files. */
	private static final class Screen {

		final List<HTMLFragment> _errors = new ArrayList<>();

		final SSEUpdateQueue _queue = new SSEUpdateQueue();

		final TableViewControl<String> _table;

		final ReactTreeControl _tree;

		final ReactDataGridControl _grid;

		final ReactPanelControl _panel;

		final FieldModel _files = new AbstractFieldModel(List.of());

		final ReactFileChipsControl _field;

		final FieldModel _images = new AbstractFieldModel(Arrays.asList(image("a.png"), image("b.png")));

		final ReactImageFieldControl _imageField;

		final ReactMenuControl _menu;

		final FileTarget _onNode = new FileTarget(DropMode.ONTO);

		final FileTarget _onRow = new FileTarget(DropMode.ONTO);

		final FileTarget _onCell = new FileTarget(DropMode.ONTO);

		final FileTarget _onPanel = new FileTarget(DropMode.CONTROL);

		/** The files chosen for an entry of the menu, by the entry. */
		final Map<String, List<BinaryData>> _chosen = new HashMap<>();

		final ReactControl _root;

		Screen(String... rows) {
			ErrorSink sink = new ErrorSink() {
				@Override
				public void showError(HTMLFragment content) {
					_errors.add(content);
				}

				@Override
				public void showWarning(HTMLFragment content) {
					_errors.add(content);
				}

				@Override
				public void showInfo(HTMLFragment content) {
					_errors.add(content);
				}
			};
			ReactContext context = new ForwardingReactContext(
				new DefaultReactContext("", "test", _queue, new ReactWindowRegistry("test"))) {
				@Override
				public ErrorSink getErrorSink() {
					return sink;
				}
			};
			// Ids the other screens do not use.
			for (int n = 0, cnt = ++_screens * 10; n < cnt; n++) {
				context.allocateId();
			}

			List<Column<String, ?>> columns =
				List.of(DefaultColumn.<String, String> builder("name", value -> value).build());
			_table = new TableViewControl<>(context,
				DefaultTableView.create(columns, new ListRowSource<>(List.of(rows), columns)), false);
			_table.setDropTarget(_onRow);

			DefaultTreeUINodeModel model = new DefaultTreeUINodeModel(builder(rows), ROOT);
			model.setRootVisible(false);
			_tree = new ReactTreeControl(context, model, new DefaultMultiSelectionModel<>(SelectionModelOwner.NO_OWNER),
				(ctx, node) -> new ReactTextControl(ctx, String.valueOf(node)));
			_tree.setDropTarget(_onNode);

			_grid = new ReactDataGridControl(context);
			_grid.setRows(List.of(new ColumnHeader(TODO, "To do"), new ColumnHeader(DONE, "Done")), List.of(
				new Row(NOW, "Now", List.of(List.of(), List.of())),
				new Row(LATER, "Later", List.of(List.of(), List.of()))));
			_grid.setDropTarget(_onCell);

			_panel = new ReactPanelControl(context, "Panel", new ReactTextControl(context, "content"), null, null,
				false, false, false);
			_panel.setDropTarget(_onPanel);

			_field = new ReactFileChipsControl(context, _files);
			_imageField = new ReactImageFieldControl(context, _images, ImageValues.FILES, true, true);

			_menu = new ReactMenuControl(context, null, List.of(MenuEntry.item("one", "One"),
				MenuEntry.item("two", "Two")), id -> choose(context, id), () -> {
					// Closing has no effect of its own.
				});
			_menu.open();

			_root = new ReactStackControl(context,
				List.of(_table, _tree, _grid, _panel, _field, _imageField, _menu));
			_queue.setRootControl(_root);
			_root.attach();
		}

		private void choose(ReactContext context, String entry) {
			FileRequest.open(context, FileChooserDisplay.of("*", true), (files, onSettled) -> {
				_chosen.put(entry, files);
				onSettled.run();
			});
		}

		/** Chooses an entry of the menu as the browser does while the given recorder is recording. */
		FileRequest chooseEntry(ScriptRecorder recorder, String entry) {
			_menu.open();
			Map<String, Object> arguments = Map.of(MenuSelectItemArguments.ITEM_ID, entry);
			ReactCommand step =
				recorder.capture(_root, _menu, ReactMenuControl.SELECT_ITEM_COMMAND, arguments);
			try (FileRequest.Collector collector = new FileRequest.Collector(step.getAddress())) {
				_menu.executeClientCommand(ReactMenuControl.SELECT_ITEM_COMMAND, arguments);
				return collector.getRequest();
			}
		}

		ScriptingNodeView node(String address) {
			return find(ScriptingSession.forRoot(_root).observe(), address);
		}

		String address(ReactControl control) {
			return ScriptingSession.forRoot(_root).addressOf(control);
		}
	}

	/** Files dropped on a tree node are recorded with the key of the node, and drop on it again. */
	public void testDropOnTreeNode() {
		Screen recording = new Screen("r1", "r2");
		UploadArguments step = UploadRecording.record(recording._root, recording._tree,
			drop(recording._tree.objectIdentities().idOf("r2"), DropZone.MIDDLE, text("a.txt", "A")));

		assertEquals(recording.address(recording._tree), step.getAddress());
		assertEquals(ScriptingModelKey.toJson(null, "r2"), ((DropUploadArguments) step).getTargetKey());

		Screen fresh = new Screen("r3", "r2", "r1");
		assertFalse(fresh._tree.objectIdentities().idOf("r2")
			.equals(recording._tree.objectIdentities().idOf("r2")));
		assertNull(UploadRecording.replay(fresh._root, step));

		assertEquals(new DropLocation.Onto("r2"), fresh._onNode.location());
		assertEquals(List.of("a.txt"), names(fresh._onNode._drops.get(0).files()));
	}

	/** Files dropped on a row are recorded with the key of the row, and drop on it again. */
	public void testDropOnTableRow() {
		Screen recording = new Screen("r1", "r2");
		UploadArguments step = UploadRecording.record(recording._root, recording._table,
			drop(recording._table.objectIdentities().idOf("r1"), DropZone.MIDDLE, text("a.txt", "A")));
		assertEquals(ScriptingModelKey.toJson(null, "r1"), ((DropUploadArguments) step).getTargetKey());

		Screen fresh = new Screen("r3", "r2", "r1");
		assertNull(UploadRecording.replay(fresh._root, step));

		assertEquals(new DropLocation.Onto("r1"), fresh._onRow.location());
	}

	/** Files dropped on a cell of a grid drop on the cell of the same column and row. */
	public void testDropOnGridCell() {
		Screen recording = new Screen("r1");
		DropCell cell = new DropCell(DONE, LATER);
		UploadArguments step = UploadRecording.record(recording._root, recording._grid,
			drop(recording._grid.objectIdentities().idOf(cell), DropZone.NONE, text("a.txt", "A")));
		assertEquals(ScriptingModelKey.toJson(null, List.of(DONE, LATER)),
			((DropUploadArguments) step).getTargetKey());

		Screen fresh = new Screen("r1");
		assertNull(UploadRecording.replay(fresh._root, step));

		assertEquals(new DropLocation.Onto(cell), fresh._onCell.location());
	}

	/** Files dropped on a panel are recorded with the address of the panel and the point. */
	public void testDropOnPanel() {
		Screen recording = new Screen("r1");
		List<Part> parts = drop(null, DropZone.NONE, text("a.txt", "A"));
		parts.add(new TextPart(DropPlaceArguments.X, null, "4.5"));
		parts.add(new TextPart(DropPlaceArguments.Y, null, "6"));
		UploadArguments step = UploadRecording.record(recording._root, recording._panel, parts);
		assertEquals(recording.address(recording._panel), step.getAddress());
		assertEquals(4.5, ((DropUploadArguments) step).getX(), 0.0);

		Screen fresh = new Screen("r1");
		assertNull(UploadRecording.replay(fresh._root, step));

		assertEquals(List.of("a.txt"), names(fresh._onPanel._drops.get(0).files()));
		assertEquals(new DropLocation.Control(new DropPoint(4.5, 6)), fresh._onPanel.location());
	}

	/** Several files of one upload are one step; names, types and contents are kept exactly. */
	public void testFilesRoundTrip() throws IOException {
		byte[] binary = new byte[1024];
		for (int n = 0; n < binary.length; n++) {
			binary[n] = (byte) n;
		}
		Screen recording = new Screen("r1");
		UploadArguments step = UploadRecording.record(recording._root, recording._field, List.of(
			UploadRecording.file(UMLAUTS, "text/plain", "Größe\r\n€".getBytes(StandardCharsets.UTF_8)),
			UploadRecording.file("data.bin", "application/octet-stream", binary),
			UploadRecording.file("empty.txt", "text/plain", new byte[0])));
		assertEquals("Recording changes nothing.", List.of(), recording._files.getValue());

		Screen fresh = new Screen("r1");
		assertNull(UploadRecording.replay(fresh._root, step));

		List<?> files = (List<?>) fresh._files.getValue();
		assertEquals(3, files.size());
		assertFile(files.get(0), UMLAUTS, "text/plain", "Größe\r\n€".getBytes(StandardCharsets.UTF_8));
		assertFile(files.get(1), "data.bin", "application/octet-stream", binary);
		assertFile(files.get(2), "empty.txt", "text/plain", new byte[0]);
	}

	/** An image is replaced at its position: the key of its tile holds only for the recorded field. */
	public void testReplaceImage() {
		Screen recording = new Screen("r1");
		Object tile = ((Map<?, ?>) ((List<?>) recording.node(recording.address(recording._imageField)).state()
			.get(ReactImageFieldControl.IMAGES)).get(1)).get(ReactImageFieldControl.IMAGE_KEY);
		ImageUploadArguments step = (ImageUploadArguments) UploadRecording.record(recording._root,
			recording._imageField, List.of(new TextPart(ReactImageFieldControl.REPLACE_PART, null, (String) tile),
				UploadRecording.file("x.png", PNG, new byte[] { 1 })));
		assertNull(step.getReplace());
		assertEquals(1, step.getReplaceIndex());

		Screen fresh = new Screen("r1");
		assertNull(UploadRecording.replay(fresh._root, step));

		assertEquals(List.of("a.png", "x.png"), names((List<?>) fresh._images.getValue()));
	}

	/** Text parts a control does not declare are recorded nevertheless, those of the envelope are not. */
	public void testUndeclaredTextParts() {
		Screen recording = new Screen("r1");
		UploadArguments step = UploadRecording.record(recording._root, recording._field, List.of(
			new TextPart("controlId", null, recording._field.getID()), new TextPart("windowName", null, "w"),
			new TextPart("mode", null, "ä"), text("a.txt", "A")));

		assertEquals(1, step.getParameters().size());
		assertEquals("mode", step.getParameters().get(0).getName());
		assertEquals("ä", step.getParameters().get(0).getValue());
	}

	/**
	 * Files chosen for a menu entry replay for the request the replayed command opens; a choice the
	 * user cancelled does not get them.
	 */
	public void testFileRequest() throws IOException {
		Screen recording = new Screen("r1");
		ScriptRecorder recorder = new ScriptRecorder();
		recorder.start();
		recording.chooseEntry(recorder, "one").executeClientCommand(FileRequest.CMD_CANCEL, Map.of());
		FileRequest request = recording.chooseEntry(recorder, "two");
		recorder.captureUpload(recording._root, request, List.of(text("a.txt", "A"), text("b.txt", "B")));

		List<ReactCommand> steps = recorder.steps();
		assertEquals("Cancelling is no step: " + steps, 3, steps.size());
		FileRequestUploadArguments upload = (FileRequestUploadArguments) steps.get(2);
		assertEquals(ScriptingSession.FILE_REQUEST, upload.getAddress());
		assertEquals(steps.get(1).getAddress(), upload.getOpenedBy());

		Screen fresh = new Screen("r1");
		for (ReactCommand step : steps) {
			fresh._menu.open();
			assertNull(UploadRecording.replay(fresh._root, step));
		}

		assertEquals(Set.of("two"), fresh._chosen.keySet());
		assertEquals(List.of("a.txt", "b.txt"), names(fresh._chosen.get("two")));
	}

	/** A step for a request no command has opened fails instead of doing nothing. */
	public void testMissingFileRequest() throws IOException {
		Screen recording = new Screen("r1");
		ScriptRecorder recorder = new ScriptRecorder();
		recorder.start();
		recorder.captureUpload(recording._root, recording.chooseEntry(recorder, "one"), List.of(text("a.txt", "A")));

		try {
			ScriptingSession.forRoot(new Screen("r1")._root).replay(recorder.steps().get(1));
		} catch (IllegalArgumentException ex) {
			return;
		}
		fail("There is no request to serve.");
	}

	/** An agent sees the open request, serves it, or cancels it. */
	public void testAgentServesFileRequest() {
		Screen screen = new Screen("r1");
		ScriptingSession session = ScriptingSession.forRoot(screen._root);
		assertNull(screen.node(ScriptingSession.FILE_REQUEST));

		String menu = screen.address(screen._menu);
		session.act(menu, ReactMenuControl.SELECT_ITEM_COMMAND, Map.of(MenuSelectItemArguments.ITEM_ID, "one"));
		ScriptingNodeView request = screen.node(ScriptingSession.FILE_REQUEST);
		String schema =
			ScriptingNodeView.toJson(action(request, UploadArguments.COMMAND_NAME).argsSchema().schema());
		for (String property : List.of(UploadArguments.FILES, FileRequestUploadArguments.OPENED_BY,
			UploadedFile.CONTENT, "name", "data")) {
			assertTrue("The schema describes '" + property + "': " + schema, schema.contains("\"" + property + "\": {"));
		}
		assertFalse("The schema names no envelope property: " + schema,
			schema.contains("\"" + ReactCommand.ADDRESS + "\": {"));
		assertNull("The request is no control.", session.resolve(ScriptingSession.FILE_REQUEST));

		session.act(ScriptingSession.FILE_REQUEST, FileRequest.CMD_CANCEL, Map.of());
		assertNull(screen.node(ScriptingSession.FILE_REQUEST));

		screen._menu.open();
		session.act(menu, ReactMenuControl.SELECT_ITEM_COMMAND, Map.of(MenuSelectItemArguments.ITEM_ID, "two"));
		UploadArguments files =
			UploadRecording.record(screen._root, screen._field, List.of(text("a.txt", "A")));
		new InteractionWithoutSession().runWithContext(() -> session.act(ScriptingSession.FILE_REQUEST,
			UploadArguments.COMMAND_NAME, UploadRecording.filesArgument(files)));
		assertEquals(List.of("a.txt"), names(screen._chosen.get("two")));
	}

	/** A file above the limit of the control is refused in the replay, and shown as in the browser. */
	public void testTooLargeFile() {
		Screen recording = new Screen("r1");
		UploadArguments step = UploadRecording.record(recording._root, recording._field,
			List.of(text("small.txt", "A"), text("large.txt", "0123456789")));

		Screen fresh = new Screen("r1");
		fresh._field.setMaxUploadSize(5);
		TopLogicException failure = UploadRecording.replay(fresh._root, step);

		assertNotNull(failure);
		assertEquals(I18NConstants.ERROR_UPLOAD_TOO_LARGE__LIMIT.fill(UploadSupport.sizeLabel(5)),
			failure.getErrorKey());
		assertEquals("The refusal is shown.", 1, fresh._errors.size());
		assertEquals("Nothing is uploaded.", List.of(), fresh._files.getValue());
	}

	/** A field that shows a refusal by itself lets the step fail with it. */
	public void testTooManyFilesOfField() {
		Screen recording = new Screen("r1");
		UploadArguments step = UploadRecording.record(recording._root, recording._field,
			List.of(text("a.txt", "A"), text("b.txt", "B")));

		Screen fresh = new Screen("r1");
		fresh._field.setMaxCount(1);
		TopLogicException failure = UploadRecording.replay(fresh._root, step);

		assertNotNull(failure);
		assertEquals("The message is shown in the field only.", 0, fresh._errors.size());
		String state = fresh._field.stateAsJSON();
		assertTrue(state, state.contains(Resources.getInstance().getString(failure.getErrorKey())));
		assertEquals(List.of(), fresh._files.getValue());
	}

	/** A control taking no files offers no upload and refuses one. */
	public void testRefusedWithoutDropTarget() {
		Screen recording = new Screen("r1");
		UploadArguments step = UploadRecording.record(recording._root, recording._panel,
			drop(null, DropZone.NONE, text("a.txt", "A")));
		assertNotNull(action(recording.node(step.getAddress()), UploadArguments.COMMAND_NAME));

		Screen fresh = new Screen("r1");
		fresh._panel.setDropTarget(null);
		assertNull(action(fresh.node(step.getAddress()), UploadArguments.COMMAND_NAME));
		assertNotNull(UploadRecording.replay(fresh._root, step));
	}

	/** A field that is not editable refuses files. */
	public void testReadOnlyField() {
		Screen recording = new Screen("r1");
		UploadArguments step =
			UploadRecording.record(recording._root, recording._field, List.of(text("a.txt", "A")));

		Screen fresh = new Screen("r1");
		((AbstractFieldModel) fresh._files).setEditable(false);
		assertNotNull(UploadRecording.replay(fresh._root, step));
		assertEquals(List.of(), fresh._files.getValue());
	}

	/** The description of a step names its files, and its displayed arguments leave out their content. */
	public void testDisplay() {
		Screen recording = new Screen("r1");
		UploadArguments step = UploadRecording.record(recording._root, recording._tree,
			drop(recording._tree.objectIdentities().idOf("r1"), DropZone.MIDDLE, text("a.txt", "A"),
				text("b.txt", "B")));

		String description = ReactCommands.describe(step);
		assertTrue(description, description.contains("a.txt, b.txt"));
		assertTrue(description, description.contains("r1"));
		assertFalse(description, description.contains("{") || description.contains("["));
		assertEquals(List.of("a.txt", "b.txt"), ReactCommands.displayArguments(step).get(UploadArguments.FILES));
		assertEquals("The step itself is unchanged.", 2, step.getFiles().size());
	}

	/** While nothing is recorded, an upload is passed on as it is. */
	public void testNotRecording() throws IOException {
		Screen screen = new Screen("r1");
		ScriptRecorder recorder = new ScriptRecorder();
		List<Part> parts = List.of(text("a.txt", "A"));

		assertSame(parts, recorder.captureUpload(screen._root, screen._field, parts));
		assertEquals(List.of(), recorder.steps());
	}

	private static ScriptingNodeView find(ScriptingNodeView node, String address) {
		if (address.equals(node.address())) {
			return node;
		}
		for (ScriptingNodeView child : node.children()) {
			ScriptingNodeView result = find(child, address);
			if (result != null) {
				return result;
			}
		}
		return null;
	}

	private static ScriptingAction action(ScriptingNodeView node, String command) {
		return node.actions().stream().filter(action -> command.equals(action.command())).findFirst().orElse(null);
	}

	private static void assertFile(Object value, String name, String contentType, byte[] content)
			throws IOException {
		BinaryData file = (BinaryData) value;
		assertEquals(name, file.getName());
		assertEquals(contentType, file.getContentType());
		assertTrue("Content of " + name, Arrays.equals(content, StreamUtilities.readStreamContents(file)));
	}

	private static List<Part> drop(String targetKey, DropZone zone, Part... files) {
		List<Part> result = new ArrayList<>();
		if (targetKey != null) {
			result.add(new TextPart(DropPlaceArguments.TARGET_KEY, null, targetKey));
		}
		result.add(new TextPart(DropPlaceArguments.ZONE, null, zone.wireName()));
		result.addAll(List.of(files));
		return result;
	}

	private static Part text(String name, String content) {
		return new TextPart(UploadSupport.FILE_PART, name, content);
	}

	private static BinaryData image(String name) {
		return BinaryDataFactory.createBinaryData(name.getBytes(StandardCharsets.UTF_8), PNG, name);
	}

	private static List<String> names(List<?> files) {
		return files.stream().map(file -> ((BinaryData) file).getName()).toList();
	}

	private static TreeBuilder<DefaultTreeUINode> builder(String... nodes) {
		return new TreeBuilder<>() {
			@Override
			public DefaultTreeUINode createNode(AbstractMutableTLTreeModel<DefaultTreeUINode> model,
					DefaultTreeUINode parent, Object userObject) {
				return new DefaultTreeUINode(model, parent, userObject);
			}

			@Override
			public List<DefaultTreeUINode> createChildList(DefaultTreeUINode node) {
				List<DefaultTreeUINode> result = new ArrayList<>();
				if (ROOT.equals(node.getBusinessObject())) {
					for (String child : nodes) {
						result.add(createNode(node.getModel(), node, child));
					}
				}
				return result;
			}

			@Override
			public boolean isFinite() {
				return true;
			}
		};
	}

	/**
	 * The test suite, started with the resource bundles the controls need, the types of files, and
	 * the {@link ModelResolver} the recorded keys are built and resolved with.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestUploadReplay.class, ResourcesModule.Module.INSTANCE,
				ModelResolver.Module.INSTANCE, MimeTypesModule.Module.INSTANCE));
	}

}
