/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.dnd;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.layout.react.control.CommandFailures;
import test.com.top_logic.layout.view.dnd.FileDrops;
import test.com.top_logic.layout.view.model.DeletableItem;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.mime.MimeTypesModule;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.react.ForwardingReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.dnd.AcceptedKinds;
import com.top_logic.layout.react.control.dnd.DraggedObject;
import com.top_logic.layout.react.control.dnd.DropArguments;
import com.top_logic.layout.react.control.dnd.DropCell;
import com.top_logic.layout.react.control.dnd.DropEvent;
import com.top_logic.layout.react.control.dnd.DropLocation;
import com.top_logic.layout.react.control.dnd.DropMode;
import com.top_logic.layout.react.control.dnd.DropPlaceArguments;
import com.top_logic.layout.react.control.dnd.DropSupport;
import com.top_logic.layout.react.control.dnd.DropZone;
import com.top_logic.layout.react.control.dnd.FileDropEvent;
import com.top_logic.layout.react.control.table.TableViewControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.VetoFixture;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.ViewAction;
import com.top_logic.layout.view.command.ViewExecutabilityRule;
import com.top_logic.table.Column;
import com.top_logic.table.impl.DefaultColumn;
import com.top_logic.table.impl.DefaultTableView;
import com.top_logic.table.impl.ListRowSource;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests a drop publishing its location on channels a form with unsaved input depends on: the drop
 * happens as a whole or not at all, whatever the user answers.
 */
public class TestDropVeto extends TestCase {

	private static final String OLD = "old";

	private static final String A = "a";

	private static final String B = "b";

	private static final String LOCKED = "Locked by now.";

	private VetoFixture _window;

	private ReactContext _context;

	private TableViewControl<String> _table;

	private ViewChannel _target;

	/** What the actions of the drops ran with, together with the target channel's value then. */
	private List<String> _applied;

	/** The messages shown to the user. */
	private List<String> _shown;

	private boolean _enabled;

	private Object _refusal;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_window = new VetoFixture();
		_shown = new ArrayList<>();
		ErrorSink sink = new ErrorSink() {
			@Override
			public void showError(HTMLFragment content) {
				_shown.add(render(content));
			}

			@Override
			public void showWarning(HTMLFragment content) {
				_shown.add(render(content));
			}

			@Override
			public void showInfo(HTMLFragment content) {
				_shown.add(render(content));
			}
		};
		_context = new DefaultViewContext(new ForwardingReactContext(_window.context) {
			@Override
			public ErrorSink getErrorSink() {
				return sink;
			}
		});
		_target = _window.channel("target", OLD);
		_applied = new ArrayList<>();
		_enabled = true;
		_refusal = null;

		List<Column<String, ?>> columns =
			List.of(DefaultColumn.<String, String> builder("value", value -> value).build());
		_table = new TableViewControl<>(_context,
			DefaultTableView.create(columns, new ListRowSource<>(List.of(A, B), columns)), false);
		_table.setDragSource("row");
		_table.attach();
	}

	/** While the question is open and after "Cancel", nothing of the drop has happened. */
	public void testCancel() {
		acceptObjects(DropSignature.ONTO, Map.of(DropReference.TARGET, _target));

		drop(B);
		assertTrue("The user is asked.", _window.dialogs.isOpen());
		assertNothingHappened();

		_window.dialogs.cancel();
		assertNothingHappened();
		assertTrue("The unsaved input is kept.", _window.form.isDirty());
	}

	/** After "Discard", the target is published and the actions run, once. */
	public void testDiscard() {
		acceptObjects(DropSignature.ONTO, Map.of(DropReference.TARGET, _target));

		drop(B);
		_window.dialogs.discard();

		assertEquals(B, _target.get());
		assertEquals(List.of("[a] on b"), _applied);
		assertEquals(1, _window.dialogs.opened());
	}

	/** The follow-up of the control, e.g. the order of a cell, runs with the drop only. */
	public void testFollowUp() {
		DropBinding binding = acceptObjects(DropSignature.ONTO, Map.of(DropReference.TARGET, _target));
		List<String> followed = new ArrayList<>();
		DropEvent event = new DropEvent(
			_table, "row", List.of(DraggedObject.withoutTree(A)),
			new DropLocation.Onto(B));

		try {
			binding.onDrop(event, () -> followed.add("done"));
			fail("The unsaved input is asked about.");
		} catch (ChannelVetoException veto) {
			assertEquals(List.of(), followed);
			_window.form.executeDiscard();
			veto.getContinuation().run();
		}

		assertEquals(List.of("[a] on b"), _applied);
		assertEquals(List.of("done"), followed);
	}

	/** Where the second of two channels asks, the first one has its former value until the answer. */
	public void testSecondChannelAsks() {
		ViewChannel parent = new DefaultViewChannel("parent");
		parent.set(OLD);
		Map<DropReference, ViewChannel> channels = new LinkedHashMap<>();
		channels.put(DropReference.PARENT, parent);
		channels.put(DropReference.BEFORE, _target);
		DropBinding binding = acceptObjects(DropSignature.ORDERED_TREE, channels);
		DropEvent event = new DropEvent(
			_table, "row", List.of(DraggedObject.withoutTree(A)),
			new DropLocation.Insert("root", B));

		try {
			binding.onDrop(event);
			fail("The unsaved input is asked about.");
		} catch (ChannelVetoException veto) {
			assertEquals("Nothing is written while the user is asked.", OLD, parent.get());
			assertNothingHappened();
			_window.form.executeDiscard();
			veto.getContinuation().run();
		}

		assertEquals("root", parent.get());
		assertEquals(List.of("[a] on b"), _applied);
	}

	/** A channel refusing finally leaves the other one unchanged, too. */
	public void testSecondChannelRefusesFinally() {
		_window.form.executeDiscard();
		_window.refuseFinally = true;
		ViewChannel parent = new DefaultViewChannel("parent");
		parent.set(OLD);
		Map<DropReference, ViewChannel> channels = new LinkedHashMap<>();
		channels.put(DropReference.PARENT, parent);
		channels.put(DropReference.BEFORE, _target);
		DropBinding binding = acceptObjects(DropSignature.ORDERED_TREE, channels);

		try {
			binding.onDrop(new DropEvent(_table, "row",
				List.of(DraggedObject.withoutTree(A)),
				new DropLocation.Insert("root", B)));
			fail("The channel refuses.");
		} catch (VetoFixture.Refused expected) {
			assertEquals(OLD, parent.get());
			assertNothingHappened();
		}
	}

	/** A drop refused by the time of the answer is not made, and the user is told why. */
	public void testRefusedMeanwhile() {
		acceptObjects(DropSignature.ONTO, Map.of(DropReference.TARGET, _target));
		drop(B);
		_refusal = LOCKED;

		TopLogicException failure =
			CommandFailures.failure("The drop is refused by now.", () -> _window.dialogs.discard());
		assertTrue(CommandErrors.messages(failure).contains(ResKey.text(LOCKED)));
		assertNothingHappened();
	}

	/** A drop disabled by the time of the answer is not made. */
	public void testDisabledMeanwhile() {
		acceptObjects(DropSignature.ONTO, Map.of(DropReference.TARGET, _target));
		drop(B);
		_enabled = false;

		CommandFailures.failure("The drop is disabled by now.", () -> _window.dialogs.discard());
		assertNothingHappened();
	}

	/** An object that may not be dragged any more is not dropped. */
	public void testDragSwitchedOffMeanwhile() {
		acceptObjects(DropSignature.ONTO, Map.of(DropReference.TARGET, _target));
		drop(B);
		_table.setDragSource(null, object -> false);

		CommandFailures.failure("The object cannot be dragged by now.", () -> _window.dialogs.discard());
		assertNothingHappened();
	}

	/** A drop on a control that is gone by the time of the answer is not made. */
	public void testControlGoneMeanwhile() {
		acceptObjects(DropSignature.ONTO, Map.of(DropReference.TARGET, _target));
		drop(B);
		_table.cleanupTree();

		_window.dialogs.discard();
		assertNothingHappened();
	}

	/** While the question is open and after "Cancel", no dropped file is processed or reported. */
	public void testCancelFiles() {
		acceptFiles();

		dropFiles("one.txt", "two.txt");
		assertTrue("The user is asked.", _window.dialogs.isOpen());
		assertNothingHappened();
		assertEquals(List.of(), _shown);

		_window.dialogs.cancel();
		assertNothingHappened();
		assertEquals(List.of(), _shown);
		assertEquals("The user is asked once for all files.", 1, _window.dialogs.opened());
	}

	/** After "Discard", all files are processed, in their order and with their content. */
	public void testDiscardFiles() {
		acceptFiles();

		dropFiles("one.txt", "two.txt");
		_window.dialogs.discard();

		assertEquals(B, _target.get());
		assertEquals(List.of("one.txt: content on b", "two.txt: content on b"), _applied);
		assertEquals(List.of(), _shown);
		assertEquals(1, _window.dialogs.opened());
	}

	/** The question may come up for a later file: the files before it stay processed. */
	public void testLaterFileAsks() {
		_window.form.executeDiscard();
		acceptFiles((context, input) -> {
			// The user goes on entering something, and another target is published.
			_target.set(OLD);
			_window.form.edit();
			return input;
		});

		dropFiles("one.txt", "two.txt", "three.txt");
		assertEquals(List.of("one.txt: content on b"), _applied);
		_window.dialogs.discard();
		assertEquals(List.of("one.txt: content on b", "two.txt: content on b"), _applied);
		assertTrue("The third file asks again.", _window.dialogs.isOpen());

		_window.dialogs.cancel();
		assertEquals(2, _applied.size());
		assertEquals(List.of(), _shown);
	}

	/** The follow-up of a drop of files runs after the last file, and not after "Cancel". */
	public void testFilesFollowUp() {
		DropBinding binding = acceptFiles();
		List<String> settled = new ArrayList<>();
		FileDropEvent event =
			new FileDropEvent(
				List.of(BinaryDataFactory.createBinaryData("content".getBytes(),
					"text/plain", "one.txt")),
				Map.of(DropMode.ONTO,
					new DropLocation.Onto(B)));

		binding.onFileDrop(event, () -> settled.add("first"));
		_window.dialogs.cancel();
		assertEquals(List.of(), settled);

		binding.onFileDrop(event, () -> settled.add("second"));
		assertEquals(List.of(), settled);
		_window.dialogs.discard();
		assertEquals(List.of("second"), settled);
	}

	/** Files refused by the time of the answer are reported, each with the reason. */
	public void testFilesRefusedMeanwhile() {
		acceptFiles();
		dropFiles("one.txt", "two.txt");
		_refusal = LOCKED;

		_window.dialogs.discard();

		assertNothingHappened();
		assertEquals(2, _shown.size());
		assertTrue(_shown.get(0), _shown.get(0).contains("one.txt") && _shown.get(0).contains(LOCKED));
		assertTrue(_shown.get(1), _shown.get(1).contains("two.txt") && _shown.get(1).contains(LOCKED));
	}

	/** Files dropped on a control that is gone by the time of the answer are reported. */
	public void testFilesControlGoneMeanwhile() {
		acceptFiles();
		dropFiles("one.txt", "two.txt");
		_table.cleanupTree();

		_window.dialogs.discard();

		assertNothingHappened();
		assertEquals("Each file is reported.", 2, _shown.size());
	}

	/** A drop whose dragged object is deleted by the time of the answer is refused. */
	public void testDraggedObjectDeletedMeanwhile() {
		DeletableItem dragged = new DeletableItem("the dragged one");
		assertRefusedAsDeleted(dragged, List.of(DraggedObject.withoutTree(dragged)), DropSignature.ONTO,
			DropReference.TARGET, new DropLocation.Onto(B));
	}

	/** A drop whose target is deleted by the time of the answer is refused. */
	public void testTargetDeletedMeanwhile() {
		DeletableItem target = new DeletableItem("the target");
		assertRefusedAsDeleted(target, List.of(DraggedObject.withoutTree(A)), DropSignature.ONTO,
			DropReference.TARGET, new DropLocation.Onto(target));
	}

	/** An insertion before an item that is deleted by the time of the answer is refused. */
	public void testNextItemDeletedMeanwhile() {
		DeletableItem before = new DeletableItem("the next one");
		assertRefusedAsDeleted(before, List.of(DraggedObject.withoutTree(A)), DropSignature.ORDERED_TREE,
			DropReference.BEFORE, new DropLocation.Insert(null, before));
	}

	/** The cell of a grid whose row object is deleted by the time of the answer takes no drop. */
	public void testCellDeletedMeanwhile() {
		DeletableItem row = new DeletableItem("the row");
		assertRefusedAsDeleted(row, List.of(DraggedObject.withoutTree(A)), DropSignature.CELL,
			DropReference.COLUMN, new DropLocation.Onto(new DropCell("column", row)));
	}

	/** A drop on a place with a further value that is deleted by the time of the answer is refused. */
	public void testArgumentDeletedMeanwhile() {
		DeletableItem argument = new DeletableItem("the argument");
		assertRefusedAsDeleted(argument, List.of(DraggedObject.withoutTree(A)), DropSignature.ONTO,
			DropReference.TARGET, new DropLocation.Onto(B, null, Map.of("row", List.of(argument))));
	}

	private void assertRefusedAsDeleted(DeletableItem deleted, List<DraggedObject> items, DropSignature signature,
			DropReference published, DropLocation location) {
		DropBinding binding = acceptObjects(signature, Map.of(published, _target));
		try {
			binding.onDrop(new DropEvent(_table, "row", items, location));
			fail("The unsaved input is asked about.");
		} catch (ChannelVetoException veto) {
			_window.form.executeDiscard();
			deleted.markDeleted();

			TopLogicException failure =
				CommandFailures.failure("The object is deleted by now.", veto.getContinuation());
			assertTrue(CommandErrors.messages(failure).contains(
				com.top_logic.layout.react.I18NConstants.ERROR_OBJECT_DELETED_MEANWHILE));
			assertNothingHappened();
		}
	}

	/** Files dropped on a target that is deleted by the time of the answer are reported, each of them. */
	public void testFilesTargetDeletedMeanwhile() {
		DropBinding binding = acceptFiles();
		DeletableItem target = new DeletableItem("the target");
		List<String> settled = new ArrayList<>();

		binding.onFileDrop(new FileDropEvent(List.of(file("one.txt"), file("two.txt")),
			Map.of(DropMode.ONTO, new DropLocation.Onto(target))), () -> settled.add("settled"));
		target.markDeleted();
		_window.dialogs.discard();

		assertNothingHappened();
		assertEquals(2, _shown.size());
		String reason = Resources.getInstance()
			.getString(com.top_logic.layout.react.I18NConstants.ERROR_OBJECT_DELETED_MEANWHILE);
		assertTrue(_shown.get(0), _shown.get(0).contains("one.txt") && _shown.get(0).contains(reason));
		assertTrue(_shown.get(1), _shown.get(1).contains("two.txt") && _shown.get(1).contains(reason));
		assertEquals(List.of("settled"), settled);
	}

	private static BinaryData file(String name) {
		return BinaryDataFactory.createBinaryData("content".getBytes(), "text/plain", name);
	}

	private void assertNothingHappened() {
		assertEquals("The target channel has its former value.", OLD, _target.get());
		assertEquals("No action ran.", List.of(), _applied);
	}

	/** Lets the table accept its own rows, dropped with the given references on the given channels. */
	private DropBinding acceptObjects(DropSignature signature, Map<DropReference, ViewChannel> channels) {
		ViewAction action = (context, input) -> {
			_applied.add(input + " on " + _target.get());
			return input;
		};
		DropBinding binding = new DropBinding(_context, List.of(new DropBinding.Drop(AcceptedKinds.ANY, signature,
			channels, List.of(action), this::state, ViewExecutabilityRule.ALWAYS_EXECUTABLE, arguments -> _refusal)));
		_table.setDropTarget(binding);
		return binding;
	}

	private DropBinding acceptFiles(ViewAction... followUps) {
		List<ViewAction> actions = new ArrayList<>();
		actions.add((context, input) -> {
			BinaryData file = (BinaryData) input;
			try {
				_applied.add(file.getName() + ": " + new String(file.getStream().readAllBytes()) + " on "
					+ _target.get());
			} catch (IOException ex) {
				throw new AssertionError(ex);
			}
			return input;
		});
		actions.addAll(List.of(followUps));
		DropBinding binding = new DropBinding(_context, List.of(), List.of(new DropBinding.FileDrop("*", true,
			DropSignature.ONTO, Map.of(DropReference.TARGET, _target), actions, this::state,
			ViewExecutabilityRule.ALWAYS_EXECUTABLE, arguments -> _refusal,
			com.top_logic.layout.view.dnd.DropArguments.defaultNames(DropSignature.ONTO), List::of)));
		_table.setDropTarget(binding);
		return binding;
	}

	private ExecutableState state() {
		return _enabled ? ExecutableState.EXECUTABLE : ExecutableState.NOT_EXEC_DISABLED;
	}

	/** Drops the row {@link #A} on the given row. */
	private void drop(String target) {
		_table.executeCommand(DropSupport.CMD_DROP, Map.of(
			DropArguments.SOURCE, _table.getID(),
			DropArguments.KEYS, List.of(key(A)),
			DropArguments.SELECTION, Boolean.FALSE,
			DropPlaceArguments.TARGET_KEY, key(target),
			DropPlaceArguments.ZONE, DropZone.MIDDLE.wireName()));
	}

	/** Drops files on the row {@link #B}. */
	private void dropFiles(String... names) {
		FileDrops.dropAt(_table, key(B), DropZone.MIDDLE, names);
	}

	private String key(String row) {
		return _table.rowIdAt(List.of(A, B).indexOf(row));
	}

	private static String render(HTMLFragment message) {
		TagWriter out = new TagWriter();
		try {
			message.write(new DummyDisplayContext(), out);
		} catch (IOException ex) {
			throw new AssertionError(ex);
		}
		return out.toString();
	}

	/**
	 * Suite requiring the resources of the table and the messages, the types of dropped files, and the
	 * labels of the objects a drop is about.
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(TestDropVeto.class,
			ServiceTestSetup.createStarterFactoryForModules(TypeIndex.Module.INSTANCE,
				ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
				MimeTypesModule.Module.INSTANCE, LabelProviderService.Module.INSTANCE));
	}

}
