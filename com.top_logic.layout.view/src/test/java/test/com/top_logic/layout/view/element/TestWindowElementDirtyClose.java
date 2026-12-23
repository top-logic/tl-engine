/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.element;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.DefaultFileManager;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.I18NConstants;
import com.top_logic.layout.react.control.button.MessageButtonType;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.ReactDialogControl;
import com.top_logic.layout.react.control.overlay.ReactDialogManagerControl;
import com.top_logic.layout.react.control.overlay.ReactWindowControl;
import com.top_logic.layout.react.dirty.DirtyChannel;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.ButtonState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.command.CancelDialogCommand;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.command.OpenDialogAction;
import com.top_logic.layout.view.element.WindowElement;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.util.Resources;

/**
 * Tests that closing a dialog displayed in a {@link WindowElement} with its close button or by
 * dismissing it - Escape, a click on the backdrop - asks the user about the input the dialog holds
 * unsaved, while a close of the application or an explicit cancel command closes it right away.
 */
public class TestWindowElementDirtyClose extends TestCase {

	/** The dialog view: a window without content. */
	private static final String VIEW = "dialog-window.view.xml";

	private File _webapp;

	private FileManager _fileManagerBefore;

	private SSEUpdateQueue _sseQueue;

	private ViewContext _page;

	private ReactDialogManagerControl _manager;

	private List<String> _closed;

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		_webapp = Files.createTempDirectory("tl-window-dirty-close").toFile();
		File views = new File(_webapp, ViewLoader.VIEW_BASE_PATH.substring(1));
		views.mkdirs();
		copyFixture(VIEW, new File(views, VIEW));
		_fileManagerBefore = FileManager.getInstanceOrNull();
		FileManager.setInstance(new DefaultFileManager(_webapp));

		_sseQueue = new SSEUpdateQueue();
		_page = new DefaultViewContext(new PageContext(_sseQueue));
		_manager = new ReactDialogManagerControl(_page);
		_closed = new ArrayList<>();

		OpenDialogAction.openDialog(_page, ViewLoader.fullPath(VIEW), true, Map.of(), List.of(),
			result -> _closed.add(result.isOk() ? "ok" : "cancelled"));
	}

	@Override
	protected void tearDown() throws Exception {
		_sseQueue.shutdown();
		FileManager.setInstance(_fileManagerBefore);
		FileUtilities.deleteR(_webapp);

		super.tearDown();
	}

	/** A dialog without unsaved input is closed by its close button right away. */
	public void testCleanDialogClosesAtOnce() {
		window().executeCommand(ReactWindowControl.CLOSE_COMMAND, Map.of());

		assertEquals(List.of("cancelled"), _closed);
		assertEquals(0, openDialogs());
	}

	/** A dialog without unsaved input is closed by a click on its backdrop right away. */
	public void testCleanDialogIsDismissedAtOnce() {
		dialog(0).executeCommand(ReactDialogControl.CLOSE_COMMAND, Map.of());

		assertEquals(List.of("cancelled"), _closed);
		assertEquals(0, openDialogs());
	}

	/** The close button asks about unsaved input; discarding it closes the dialog. */
	public void testCloseButtonAsksAboutUnsavedInput() {
		UnsavedInput input = makeDirty();

		window().executeCommand(ReactWindowControl.CLOSE_COMMAND, Map.of());
		assertAsked();

		click(discardLabel());
		assertTrue("The input is discarded.", input.isDiscarded());
		assertEquals(List.of("cancelled"), _closed);
		assertEquals(0, openDialogs());
	}

	/** Cancelling the question leaves the dialog and its unsaved input as they are. */
	public void testCancelKeepsDialogAndInput() {
		UnsavedInput input = makeDirty();

		window().executeCommand(ReactWindowControl.CLOSE_COMMAND, Map.of());
		assertAsked();

		click(cancelLabel());
		assertFalse("The input is kept.", input.isDiscarded());
		assertTrue("The input is still unsaved.", dirtyChannel().hasDirtyHandlers());
		assertEquals(List.of(), _closed);
		assertEquals("The dialog stays open.", 1, openDialogs());
	}

	/** A click on the backdrop asks about unsaved input like the close button. */
	public void testBackdropAsksAboutUnsavedInput() {
		UnsavedInput input = makeDirty();

		dialog(0).executeCommand(ReactDialogControl.CLOSE_COMMAND, Map.of());
		assertAsked();

		click(discardLabel());
		assertTrue("The input is discarded.", input.isDiscarded());
		assertEquals(List.of("cancelled"), _closed);
		assertEquals(0, openDialogs());
	}

	/** A close of the application closes a dialog with unsaved input without asking. */
	public void testCloseOfTheApplicationIgnoresUnsavedInput() {
		makeDirty();

		_manager.closeTopDialog(DialogResult.cancelled());

		assertEquals(List.of("cancelled"), _closed);
		assertEquals(0, openDialogs());
	}

	/** An explicit cancel command discards unsaved input without asking. */
	public void testCancelCommandIgnoresUnsavedInput() {
		makeDirty();

		CancelDialogCommand cancel =
			new CancelDialogCommand(null, TypedConfiguration.newConfigItem(CancelDialogCommand.Config.class));
		cancel.execute(_page, null);

		assertEquals(List.of("cancelled"), _closed);
		assertEquals(0, openDialogs());
	}

	/**
	 * Reports unsaved input to the dialog, the way a form inside it does.
	 */
	private UnsavedInput makeDirty() {
		UnsavedInput input = new UnsavedInput();
		input.setChannel(dirtyChannel());
		dirtyChannel().updateState(input, true);
		return input;
	}

	/**
	 * The scope of unsaved input of the dialog, the one its window reports about.
	 */
	private DirtyChannel dirtyChannel() {
		return ((ViewContext) window().getReactContext()).getDirtyChannel();
	}

	private void assertAsked() {
		assertEquals("Nothing is closed before the user decided.", List.of(), _closed);
		assertEquals("The user is asked on top of the dialog.", 2, openDialogs());
	}

	/**
	 * Clicks the button with the given label in the question on top of the dialog.
	 */
	private void click(String label) {
		for (ReactButtonControl button : find(dialog(1), ReactButtonControl.class)) {
			if (label.equals(state(button).get(ButtonState.LABEL__PROP))) {
				button.executeCommand(ReactButtonControl.CMD_CLICK, Map.of());
				return;
			}
		}
		fail("No button '" + label + "' in the question.");
	}

	private static String discardLabel() {
		return Resources.getInstance().getString(I18NConstants.BUTTON_DISCARD);
	}

	private static String cancelLabel() {
		return Resources.getInstance().getString(MessageButtonType.CANCEL.getButtonLabelKey());
	}

	/**
	 * The window of the dialog under test.
	 */
	private ReactWindowControl window() {
		List<ReactWindowControl> windows = find(dialog(0), ReactWindowControl.class);
		assertEquals("The dialog is displayed in one window.", 1, windows.size());
		return windows.get(0);
	}

	/**
	 * The overlay of the dialog at the given position of the stack, bottom-most first.
	 */
	private ReactDialogControl dialog(int index) {
		return (ReactDialogControl) _manager.displayedChildren().get(index);
	}

	private int openDialogs() {
		return _manager.displayedChildren().size();
	}

	private static <T> List<T> find(ReactControl root, Class<T> type) {
		List<T> result = new ArrayList<>();
		collect(root, type, result);
		return result;
	}

	private static <T> void collect(ReactControl control, Class<T> type, List<T> result) {
		if (type.isInstance(control)) {
			result.add(type.cast(control));
		}
		for (ReactControl child : control.displayedChildren()) {
			collect(child, type, result);
		}
	}

	private static Map<?, ?> state(ReactControl control) {
		try {
			return (Map<?, ?>) JSON.fromString(control.stateAsJSON());
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state sent to the client is not JSON.", ex);
		}
	}

	private static void copyFixture(String name, File target) throws IOException {
		try (InputStream in = TestWindowElementDirtyClose.class.getResourceAsStream(name)) {
			assertNotNull("Missing fixture: " + name, in);
			Files.copy(in, Path.of(target.toURI()), StandardCopyOption.REPLACE_EXISTING);
		}
	}

	/**
	 * Input the dialog holds unsaved.
	 */
	private static class UnsavedInput implements StateHandler {

		private DirtyChannel _channel;

		private boolean _discarded;

		void setChannel(DirtyChannel channel) {
			_channel = channel;
		}

		boolean isDiscarded() {
			return _discarded;
		}

		@Override
		public boolean isDirty() {
			return !_discarded;
		}

		@Override
		public boolean hasErrors() {
			return false;
		}

		@Override
		public void executeSave() {
			throw new UnsupportedOperationException("The tests discard the input.");
		}

		@Override
		public void executeDiscard() {
			_discarded = true;
			_channel.updateState(this, false);
		}

		@Override
		public String getDescription() {
			return "input";
		}
	}

	/**
	 * The context of the displayed page, reporting no {@link ModelScope}.
	 */
	private static final class PageContext extends DefaultReactContext {

		PageContext(SSEUpdateQueue sseQueue) {
			super("", "test", sseQueue, new ReactWindowRegistry("test"));
		}

		@Override
		public ModelScope getModelScope() {
			return null;
		}
	}

	/**
	 * Test suite requiring the {@link TypeIndex} and the session resources the labels are resolved
	 * with, the {@link ThemeFactory} the buttons take their icons from, the command cliques the
	 * toolbars of the window are built from, plus the {@link SchedulerService} the event stream's
	 * heartbeat is scheduled on.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestWindowElementDirtyClose.class,
				ThreadContextManager.Module.INSTANCE, TypeIndex.Module.INSTANCE,
				ThemeFactory.Module.INSTANCE, SchedulerService.Module.INSTANCE,
				CommandCliqueService.Module.INSTANCE));
	}
}
