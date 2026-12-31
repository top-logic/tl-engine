/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control.overlay;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.overlay.CoveringDialogs;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.DialogResultHandler;
import com.top_logic.layout.react.control.overlay.ReactDialogControl;
import com.top_logic.layout.react.control.overlay.ReactDialogManagerControl;
import com.top_logic.layout.react.control.overlay.ReactWindowControl;
import com.top_logic.layout.react.dirty.DirtyChannel;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.DialogState;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests that a {@link ReactDialogManagerControl} keeps a dialog on screen that its opener has
 * marked as not {@link DialogHandle#isClosable() closable}, reports the unsaved changes of its
 * dialogs, and closes all of them for a page that is left.
 *
 * <p>
 * A dialog hosting work that is still running must not disappear under that work: neither Escape,
 * nor the close button, nor a close from the application, nor the cascade of closing a dialog
 * below it takes it off screen before its opener allows that again.
 * </p>
 *
 * <p>
 * Dismissing a dialog - a click on the backdrop, Escape outside its content - asks about the unsaved
 * changes the dialog holds before closing it.
 * </p>
 */
public class TestReactDialogManagerControl extends TestCase {

	private ReactContext _context;

	private ReactDialogManagerControl _manager;

	private List<String> _closed;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = context();
		_manager = new ReactDialogManagerControl(_context);
		_closed = new ArrayList<>();
	}

	/** Closing the topmost dialog takes it off the stack and reports its result. */
	public void testTheTopDialogIsClosedWithItsResult() {
		open("a");

		_manager.closeTopDialog(DialogResult.ok(null));

		assertEquals(List.of("a:ok"), _closed);
		assertEquals(0, openDialogs());
	}

	/**
	 * A dialog that fails to be disposed is closed with its result, as are the dialogs below it, and
	 * the failure is reported to the caller.
	 */
	public void testAFailingDialogKeepsNoOtherOpen() {
		open("below");
		open("failing");
		RuntimeException expected = new IllegalStateException("Expected in test.");
		dialog(1).addCleanupAction(() -> {
			throw expected;
		});

		try {
			_manager.closeAllDialogs(DialogResult.cancelled());
			fail("The failure must be reported.");
		} catch (IllegalStateException ex) {
			assertSame(expected, ex);
		}

		assertEquals(List.of("failing:cancelled", "below:cancelled"), _closed);
		assertEquals(0, openDialogs());
	}

	/** A dialog that is not closable survives every close addressed to it. */
	public void testASuspendedDialogStaysOpen() {
		DialogHandle dialog = open("a");
		dialog.setClosable(false);

		_manager.closeTopDialog(DialogResult.cancelled());
		dialog.close(DialogResult.ok(null));

		assertEquals("A dialog that cannot be closed reports no result.", List.of(), _closed);
		assertEquals(1, openDialogs());
	}

	/** A dialog is only closed together with everything above it, so a suspended dialog holds the one below it open, too. */
	public void testADialogUnderASuspendedOneStaysOpen() {
		DialogHandle below = open("below");
		DialogHandle suspended = open("suspended");
		suspended.setClosable(false);

		below.close(DialogResult.ok(null));
		_manager.closeTopDialog(DialogResult.cancelled());

		assertEquals("Neither the suspended dialog nor the one it covers is closed.", List.of(), _closed);
		assertEquals(2, openDialogs());
	}

	/** Revealing a dialog closes what covers it down to the first suspended dialog. */
	public void testCloseDialogsAboveStopsAtASuspendedDialog() {
		DialogHandle bottom = open("bottom");
		DialogHandle suspended = open("suspended");
		open("top");
		suspended.setClosable(false);

		_manager.closeDialogsAbove(bottom);

		assertEquals("Closing gives up at the dialog that must stay open.", List.of("top:cancelled"), _closed);
		assertEquals(2, openDialogs());
	}

	/** The dialogs covering the page are all open ones, those covering a dialog the ones above it. */
	public void testCoveringDialogs() {
		assertTrue(CoveringDialogs.ofPage(_manager).isEmpty());
		DialogHandle bottom = open("bottom");
		DialogHandle middle = open("middle");
		DialogHandle top = open("top");
		assertEquals(List.of(bottom, middle, top), _manager.openDialogs());

		assertTrue("Nothing lies above the topmost dialog.", CoveringDialogs.of(_manager, top).isEmpty());
		CoveringDialogs covering = CoveringDialogs.of(_manager, bottom);
		assertFalse(covering.isEmpty());

		bottom.setClosable(false);
		assertTrue("The covered dialog itself is not to be closed.", covering.isClosable());
		assertFalse(CoveringDialogs.ofPage(_manager).isClosable());
		middle.setClosable(false);
		assertFalse(covering.isClosable());
		middle.setClosable(true);

		covering.close();
		assertEquals(List.of("top:cancelled", "middle:cancelled"), _closed);
		assertTrue(covering.isEmpty());

		assertTrue("A dialog no longer open is covered by nothing.", CoveringDialogs.of(_manager, top).isEmpty());
	}

	/** A dialog closes as usual once its opener allows that again. */
	public void testADialogClosableAgainIsClosed() {
		DialogHandle dialog = open("a");
		dialog.setClosable(false);
		_manager.closeTopDialog(DialogResult.cancelled());

		dialog.setClosable(true);
		_manager.closeTopDialog(DialogResult.cancelled());

		assertEquals(List.of("a:cancelled"), _closed);
		assertEquals(0, openDialogs());
	}

	/** The dismiss the client sends on Escape or a backdrop click is ignored by a suspended dialog. */
	public void testTheDismissOfASuspendedDialogIsIgnored() {
		ReactDialogControl dialog = new ReactDialogControl(_context, true, () -> _closed.add("dismissed"));
		dialog.open();

		dialog.setClosable(false);
		dialog.executeCommand(ReactDialogControl.CLOSE_COMMAND, Map.of());
		assertEquals(List.of(), _closed);

		dialog.setClosable(true);
		dialog.executeCommand(ReactDialogControl.CLOSE_COMMAND, Map.of());
		assertEquals(List.of("dismissed"), _closed);
	}

	/** The close button of a suspended window is inactive: its command is ignored. */
	public void testTheCloseCommandOfASuspendedWindowIsIgnored() {
		ReactWindowControl window =
			new ReactWindowControl(_context, "title", DisplayDimension.px(450), () -> _closed.add("closed"));

		window.setClosable(false);
		window.executeCommand(ReactWindowControl.CLOSE_COMMAND, Map.of());
		assertEquals(List.of(), _closed);

		window.setClosable(true);
		window.executeCommand(ReactWindowControl.CLOSE_COMMAND, Map.of());
		assertEquals(List.of("closed"), _closed);
	}

	/** Dismissing a dialog without unsaved changes cancels it. */
	public void testTheDismissCancelsACleanDialog() {
		open("a", new DirtyChannel());

		dialog(0).executeCommand(ReactDialogControl.CLOSE_COMMAND, Map.of());

		assertEquals(List.of("a:cancelled"), _closed);
		assertEquals(0, openDialogs());
	}

	/** Dismissing a dialog opened without a channel of unsaved changes cancels it. */
	public void testTheDismissCancelsADialogWithoutInput() {
		open("a");

		dialog(0).executeCommand(ReactDialogControl.CLOSE_COMMAND, Map.of());

		assertEquals(List.of("a:cancelled"), _closed);
		assertEquals(0, openDialogs());
	}

	/**
	 * A dismiss of a dialog with unsaved changes leaves the dialog displayed and asks the user about
	 * the changes, on top of the dialog.
	 */
	public void testTheDismissOfADirtyDialogAsks() {
		DirtyChannel edited = new DirtyChannel();
		edited.updateState(new StubHandler("form"), true);
		open("a", edited);
		ReactDialogControl dialog = dialog(0);

		dialog.executeCommand(ReactDialogControl.CLOSE_COMMAND, Map.of());

		assertEquals(List.of(), _closed);
		assertEquals("The user is asked about the unsaved changes.", 2, openDialogs());
		assertSame(dialog, dialog(0));
		assertTrue("The dismissed dialog stays displayed.", isOpen(dialog));
	}

	/** Only the unsaved changes of the dismissed dialog count, not those of a dialog below it. */
	public void testTheDismissChecksOnlyTheTopDialog() {
		DirtyChannel edited = new DirtyChannel();
		edited.updateState(new StubHandler("form"), true);
		open("bottom", edited);
		open("top", new DirtyChannel());

		_manager.dismissTopDialog();

		assertEquals(List.of("top:cancelled"), _closed);
		assertEquals(1, openDialogs());
	}

	/** A dialog that is not closable is not dismissed, and nobody is asked. */
	public void testTheDismissIgnoresASuspendedDialog() {
		DirtyChannel edited = new DirtyChannel();
		edited.updateState(new StubHandler("form"), true);
		open("a", edited).setClosable(false);

		_manager.dismissTopDialog();

		assertEquals(List.of(), _closed);
		assertEquals(1, openDialogs());
	}

	/** The unsaved changes of the open dialogs are reported, each handler once. */
	public void testDirtyHandlersOfOpenDialogs() {
		DirtyChannel clean = new DirtyChannel();
		DirtyChannel edited = new DirtyChannel();
		StubHandler form = new StubHandler("form");
		edited.updateState(form, true);

		open("clean", clean);
		open("plain", null);
		open("edited", edited);

		assertEquals(List.of(form), _manager.dirtyHandlers());
	}

	/** A dialog that is closed no longer reports its unsaved changes. */
	public void testClosedDialogReportsNoDirtyHandlers() {
		DirtyChannel edited = new DirtyChannel();
		edited.updateState(new StubHandler("form"), true);
		open("edited", edited);

		_manager.closeTopDialog(DialogResult.cancelled());

		assertEquals(List.of(), _manager.dirtyHandlers());
	}

	/** Without unsaved input, no dialog reports a handler. */
	public void testNoDirtyHandlersWithoutInput() {
		open("clean", new DirtyChannel());

		assertEquals(List.of(), _manager.dirtyHandlers());
	}

	/** Closing all dialogs closes them top-down with the given result. */
	public void testCloseAllDialogs() {
		open("bottom");
		open("top");

		_manager.closeAllDialogs(DialogResult.cancelled());

		assertEquals(List.of("top:cancelled", "bottom:cancelled"), _closed);
		assertEquals(0, openDialogs());
	}

	/** Closing all dialogs stops at a dialog that is not closable, keeping it and those below. */
	public void testCloseAllDialogsStopsAtASuspendedDialog() {
		open("bottom");
		DialogHandle suspended = open("suspended");
		open("top");
		suspended.setClosable(false);

		_manager.closeAllDialogs(DialogResult.cancelled());

		assertEquals("The dialog below the suspended one stays open.", List.of("top:cancelled"), _closed);
		assertEquals(2, openDialogs());
	}

	/** A question takes the place of the one the user has not answered yet. */
	public void testQuestionReplacesTheUnansweredOne() {
		open("page");
		ask("first");
		ask("second");
		assertEquals("The former question is cancelled.", List.of("first:cancelled"), _closed);
		assertEquals("The dialog below the question stays.", 2, openDialogs());

		_manager.closeTopDialog(DialogResult.ok(null));
		ask("third");
		assertEquals("An answered question is not cancelled.", List.of("first:cancelled", "second:ok"), _closed);
		assertEquals(2, openDialogs());
	}

	/**
	 * The new question is shown in the dialog of the former one: a dialog of its own would stand beside
	 * the former one while that fades out.
	 */
	public void testQuestionTakesOverTheDialog() {
		_manager.attach();
		ReactWindowControl first = window("first");
		ReactWindowControl second = window("second");
		DialogHandle former = _manager.openQuestion(first, report("first"));
		ReactDialogControl dialog = dialog(0);

		DialogHandle current = _manager.openQuestion(second, report("second"));

		assertSame(dialog, dialog(0));
		assertEquals(List.of(second), dialog.displayedChildren());
		assertTrue(isOpen(dialog));
		assertTrue(second.isAttached());
		assertTrue("The former question is disposed.", first.isDisposed());

		former.close(DialogResult.ok(null));
		assertEquals("The former question is no longer open.", List.of("first:cancelled"), _closed);
		current.close(DialogResult.ok(null));
		assertEquals(List.of("first:cancelled", "second:ok"), _closed);
		assertEquals(0, openDialogs());
		assertTrue(second.isDisposed());
	}

	/** A former question that fails to be disposed gives way to the new one all the same. */
	public void testFormerQuestionFailsToBeDisposed() {
		_manager.attach();
		RuntimeException failure = new RuntimeException("Expected failure.");
		ReactWindowControl first = window("first");
		first.addCleanupAction(() -> {
			throw failure;
		});
		_manager.openQuestion(first, report("first"));
		ReactWindowControl second = window("second");

		try {
			_manager.openQuestion(second, report("second"));
			fail("The failure is reported.");
		} catch (RuntimeException ex) {
			assertSame(failure, ex);
		}

		assertEquals(1, openDialogs());
		assertEquals(List.of(second), dialog(0).displayedChildren());
		assertTrue(second.isAttached());
		_manager.closeTopDialog(DialogResult.ok(null));
		assertEquals(List.of("first:cancelled", "second:ok"), _closed);
	}

	/** If cancelling the former question fails, no question stays open. */
	public void testFailureCancellingTheFormerQuestion() {
		RuntimeException failure = new RuntimeException("Expected failure.");
		_manager.openQuestion(window("first"), result -> {
			throw failure;
		});
		ReactDialogControl dialog = dialog(0);

		try {
			ask("second");
			fail("The failure is reported.");
		} catch (RuntimeException ex) {
			assertSame(failure, ex);
		}

		assertEquals(0, openDialogs());
		assertTrue(dialog.isDisposed());
	}

	/** A question covered by another dialog stays until it is answered. */
	public void testCoveredQuestionStays() {
		ask("first");
		open("dialog");
		ask("second");

		assertEquals(List.of(), _closed);
		assertEquals(3, openDialogs());
	}

	private DialogHandle ask(String name) {
		return _manager.openQuestion(window(name), report(name));
	}

	private DialogHandle open(String name) {
		return open(name, null);
	}

	private DialogHandle open(String name, DirtyChannel dirtyChannel) {
		return _manager.openDialog(true, window(name), dirtyChannel, report(name));
	}

	private ReactWindowControl window(String name) {
		return new ReactWindowControl(_context, name, DisplayDimension.px(450), () -> {
			// The window's own close button is not exercised here.
		});
	}

	private DialogResultHandler<Void> report(String name) {
		return result -> _closed.add(name + (result.isOk() ? ":ok" : ":cancelled"));
	}

	/**
	 * The overlay of the dialog at the given position of the stack, bottom-most first.
	 */
	private ReactDialogControl dialog(int index) {
		List<ReactControl> dialogs = _manager.displayedChildren();
		return (ReactDialogControl) dialogs.get(index);
	}

	private static boolean isOpen(ReactDialogControl dialog) {
		Map<?, ?> state;
		try {
			state = (Map<?, ?>) JSON.fromString(dialog.stateAsJSON());
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state sent to the client is not JSON.", ex);
		}
		return Boolean.TRUE.equals(state.get(DialogState.OPEN__PROP));
	}

	/**
	 * A form with unsaved input, as far as the dialogs are concerned.
	 */
	private static class StubHandler implements StateHandler {

		private final String _description;

		StubHandler(String description) {
			_description = description;
		}

		@Override
		public boolean isDirty() {
			return true;
		}

		@Override
		public boolean hasErrors() {
			return false;
		}

		@Override
		public void executeSave() {
			// Not exercised.
		}

		@Override
		public void executeDiscard() {
			// Not exercised.
		}

		@Override
		public String getDescription() {
			return _description;
		}
	}

	/**
	 * The number of dialogs the client is told to display.
	 */
	private int openDialogs() {
		Object dialogs = state(_manager).get(ReactDialogManagerControl.DIALOGS);
		assertTrue("The client is told a list of dialogs: " + dialogs, dialogs instanceof List<?>);
		return ((List<?>) dialogs).size();
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> state(ReactDialogManagerControl manager) {
		try {
			return (Map<String, Object>) JSON.fromString(manager.stateAsJSON());
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state sent to the client is not JSON.", ex);
		}
	}

	private static ReactContext context() {
		return new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/**
	 * Test suite requiring the {@link TypeIndex} module, the resources the question about unsaved
	 * changes is labelled from, and the {@link ThemeFactory} its buttons take their icons from.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestReactDialogManagerControl.class, TypeIndex.Module.INSTANCE,
				ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
				ThemeFactory.Module.INSTANCE));
	}

}
