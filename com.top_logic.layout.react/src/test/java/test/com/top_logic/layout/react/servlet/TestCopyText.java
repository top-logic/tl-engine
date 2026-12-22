/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.servlet;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.DummyControlScope;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ForwardingReactContext;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.form.ReactTextInputControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.ReactDialogManagerControl;
import com.top_logic.layout.react.protocol.CopyTextEvent;
import com.top_logic.layout.react.protocol.SSEEvent;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.state.TextInputState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.util.Resources;

/**
 * Tests {@link SSEUpdateQueue#copyText(String, boolean)} and
 * {@link SSEUpdateQueue#handleCopyOutcome(String, boolean)}: a copied text is confirmed with a notice,
 * a text the browser refused to copy is offered in a dialog.
 */
public class TestCopyText extends TestCase {

	/** Several lines, one indented by a tab. */
	private static final String TEXT = "first\n\tsecond <b>&amp;</b>";

	/** An {@link ErrorSink} recording the information it is asked to show. */
	private static final class RecordingSink implements ErrorSink {

		final List<HTMLFragment> _infos = new ArrayList<>();

		@Override
		public void showError(HTMLFragment content) {
			fail("The outcome of a copy is no error.");
		}

		@Override
		public void showWarning(HTMLFragment content) {
			fail("The outcome of a copy is no warning.");
		}

		@Override
		public void showInfo(HTMLFragment content) {
			_infos.add(content);
		}
	}

	/** An {@link SSEUpdateQueue} recording the {@link CopyTextEvent}s sent to the client. */
	private static final class RecordingQueue extends SSEUpdateQueue {

		final List<CopyTextEvent> _copies = new ArrayList<>();

		RecordingQueue() {
			super();
		}

		@Override
		public void enqueue(SSEEvent event) {
			if (event instanceof CopyTextEvent copy) {
				_copies.add(copy);
			}
			super.enqueue(event);
		}
	}

	private final RecordingSink _sink = new RecordingSink();

	private final RecordingQueue _queue = new RecordingQueue();

	private final ReactContext _context =
		new ForwardingReactContext(new DefaultReactContext("", "w", _queue, new ReactWindowRegistry("w"))) {
			@Override
			public ErrorSink getErrorSink() {
				return _sink;
			}
		};

	/** The text, its key and the wish for a confirmation reach the client. */
	public void testEvent() {
		_queue.copyText(TEXT, true);
		_queue.copyText(TEXT, false);

		CopyTextEvent confirmed = _queue._copies.get(0);
		CopyTextEvent silent = _queue._copies.get(1);
		assertEquals(TEXT, confirmed.getText());
		assertTrue(confirmed.isConfirm());
		assertFalse(silent.isConfirm());
		assertFalse(confirmed.getKey().equals(silent.getKey()));
	}

	/** A copied text is confirmed with a notice, once, and no dialog opens. */
	public void testSuccess() throws IOException {
		ReactDialogManagerControl dialogs = displayWindow();
		String key = copy();

		_queue.handleCopyOutcome(key, true);

		assertEquals(1, _sink._infos.size());
		assertEquals(Resources.getInstance().getString(I18NConstants.NOTICE_TEXT_COPIED), render(_sink._infos.get(0)));
		assertNull(topDialog(dialogs));

		assertEquals(1, warnings(() -> _queue.handleCopyOutcome(key, true)));
		assertEquals("The outcome is reported once.", 1, _sink._infos.size());
	}

	/**
	 * A refused text is shown in a dialog above the open one, in a read-only, preformatted field,
	 * which offers to copy it, and the button of the dialog closes only this dialog.
	 */
	public void testRefusal() throws Exception {
		ReactDialogManagerControl dialogs = displayWindow();
		dialogs.openDialog(false, new ReactTextControl(_context, "below"), result -> fail("The dialog below stays."));
		ReactControl below = topDialog(dialogs);

		_queue.handleCopyOutcome(copy(), false);

		ReactControl dialog = topDialog(dialogs);
		assertNotSame(below, dialog);
		assertTrue(_sink._infos.isEmpty());

		Map<?, ?> field = state(find(dialog, ReactTextInputControl.class));
		assertEquals(TEXT, field.get(FieldState.VALUE__PROP));
		assertEquals(Boolean.FALSE, field.get(FieldState.EDITABLE__PROP));
		assertEquals(Boolean.TRUE, field.get(TextInputState.MULTILINE__PROP));
		assertEquals(Boolean.TRUE, field.get(TextInputState.PREFORMATTED__PROP));
		assertEquals(Resources.getInstance().getString(I18NConstants.COPY_TEXT_REFUSED_MESSAGE),
			find(dialog, ReactTextControl.class).getText());
		assertNotNull("The dialog is acknowledged.", find(dialog, ReactButtonControl.class));

		dialogs.closeTopDialog(DialogResult.ok(null));
		assertSame(below, topDialog(dialogs));
	}

	/** The outcome of a text nobody asked to copy is ignored. */
	public void testUnknownKey() {
		ReactDialogManagerControl dialogs = displayWindow();

		assertEquals(2, warnings(() -> {
			_queue.handleCopyOutcome("unknown", true);
			_queue.handleCopyOutcome("unknown", false);
		}));

		assertTrue(_sink._infos.isEmpty());
		assertNull(topDialog(dialogs));
	}

	/** A window displaying nothing yet logs that it cannot tell the outcome, and does not fail. */
	public void testWithoutRootControl() {
		String copied = copy();
		String refused = copy();

		assertEquals(2, warnings(() -> {
			_queue.handleCopyOutcome(copied, true);
			_queue.handleCopyOutcome(refused, false);
		}));
	}

	/** A window without dialogs logs that it cannot offer the refused text, and does not fail. */
	public void testWithoutDialogManager() {
		_queue.setRootControl(new ReactStackControl(_context, List.of()));
		String key = copy();

		assertEquals(1, warnings(() -> _queue.handleCopyOutcome(key, false)));
	}

	/** Lets the window display a page with a dialog manager. */
	private ReactDialogManagerControl displayWindow() {
		ReactDialogManagerControl result = new ReactDialogManagerControl(_context);
		_queue.setRootControl(new ReactStackControl(_context, List.of(result)));
		return result;
	}

	/** Copies {@link #TEXT} and returns the key the client reports the outcome with. */
	private String copy() {
		_queue.copyText(TEXT, true);
		return _queue._copies.get(_queue._copies.size() - 1).getKey();
	}

	/** The number of warnings {@link SSEUpdateQueue} logs while the given action runs. */
	private static long warnings(Runnable action) {
		CollectingLogListener log = new CollectingLogListener(Set.of(Level.WARN), true);
		try {
			action.run();
		} finally {
			log.deactivate();
		}
		return log.getLogEntries().stream().filter(entry -> entry.getCaller() == SSEUpdateQueue.class).count();
	}

	/** The topmost open dialog, {@code null} if none is open. */
	private static ReactControl topDialog(ReactDialogManagerControl dialogs) {
		ReactControl result = null;
		for (ReactControl dialog : dialogs.displayedChildren()) {
			result = dialog;
		}
		return result;
	}

	/** The first control of the given type displayed below the given one. */
	private static <T extends ReactControl> T find(ReactControl control, Class<T> type) {
		if (type.isInstance(control)) {
			return type.cast(control);
		}
		for (ReactControl child : control.displayedChildren()) {
			T found = find(child, type);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/** The state the control sends to the client. */
	private static Map<?, ?> state(ReactControl control) throws JSON.ParseException {
		return (Map<?, ?>) JSON.fromString(control.stateAsJSON());
	}

	private static String render(HTMLFragment fragment) throws IOException {
		TagWriter out = new TagWriter();
		fragment.write(DummyDisplayContext.forScope(new DummyControlScope()), out);
		return out.toString();
	}

	/**
	 * Suite providing the resources the texts are resolved with, and the {@link ThemeFactory} the
	 * buttons take their icons from.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestCopyText.class, TypeIndex.Module.INSTANCE,
				ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
				ThemeFactory.Module.INSTANCE));
	}
}
