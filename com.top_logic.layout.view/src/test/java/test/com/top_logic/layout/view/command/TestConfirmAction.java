/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.command;

import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.json.JSON;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.DialogResultHandler;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.TextState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.command.ConfirmAction;

/**
 * Tests the question of a {@link ConfirmAction}.
 */
public class TestConfirmAction extends AbstractSearchExpressionTest {

	/**
	 * A question quoting a text from outside the application names the invisible characters of it, if
	 * the action says so.
	 */
	public void testMarksInvisibleCharacters() throws Exception {
		assertEquals(Boolean.TRUE, question("mark-invisible='true'").get(TextState.MARK_INVISIBLE__PROP));
	}

	/** Without the option the question is an ordinary text. */
	public void testShowsTheQuestionAsItIsByDefault() throws Exception {
		assertNull(question("").get(TextState.MARK_INVISIBLE__PROP));
	}

	/** The state of the text the user is asked by a {@code <confirm>} with the given attributes. */
	private static Map<?, ?> question(String attributes) throws Exception {
		Dialogs dialogs = new Dialogs();
		SSEUpdateQueue queue = new SSEUpdateQueue();
		queue.setDialogManager(dialogs);
		DefaultViewContext context = new DefaultViewContext(
			new DefaultReactContext("", "test", queue, new ReactWindowRegistry("test")));

		TestConfiguredActionArguments
			.command("<generic-command><confirm " + attributes + " expr=\"'Really?'\"/></generic-command>")
			.execute(context, null);

		assertNotNull("The user is asked.", dialogs._opened);
		ReactTextControl text = text(dialogs._opened);
		assertNotNull("The question is a text.", text);
		assertEquals("Really?", text.getText());
		return (Map<?, ?>) JSON.fromString(text.stateAsJSON());
	}

	/** The text displayed in the tree below the given control. */
	private static ReactTextControl text(ReactControl control) {
		if (control instanceof ReactTextControl text) {
			return text;
		}
		for (ReactControl child : control.displayedChildren()) {
			ReactTextControl found = text(child);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/** Stands in for the dialogs of a window: holds the one that was opened. */
	private static class Dialogs implements DialogManager {

		ReactControl _opened;

		@Override
		public DialogHandle openDialog(boolean closeOnBackdrop, ReactControl child,
				DialogResultHandler<Void> handler) {
			_opened = child;
			return null;
		}

		@Override
		public void closeTopDialog(DialogResult<Void> result) {
			throw new UnsupportedOperationException("Nobody answers the question in these tests.");
		}

		@Override
		public void closeDialogsAbove(DialogHandle dialog) {
			throw new UnsupportedOperationException("Nothing is stacked on a confirmation.");
		}

		@Override
		public List<StateHandler> dirtyHandlers() {
			return List.of();
		}

		@Override
		public void closeAllDialogs(DialogResult<Void> result) {
			throw new UnsupportedOperationException("Nothing leaves the page in these tests.");
		}
	}

	/**
	 * Test suite with the services a script needs, and the {@link ThemeFactory} the buttons of the
	 * dialog take their icons from.
	 */
	public static Test suite() {
		return suite(TestConfirmAction.class, ThemeFactory.Module.INSTANCE);
	}
}
