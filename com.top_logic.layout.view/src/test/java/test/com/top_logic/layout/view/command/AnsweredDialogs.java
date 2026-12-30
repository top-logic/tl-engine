/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Assert;

import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.I18NConstants;
import com.top_logic.layout.react.control.button.MessageButtonType;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.DialogResultHandler;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.util.Resources;

/**
 * Stands in for the dialogs of the window in a test: counts the ones opened, and answers the one open.
 */
public class AnsweredDialogs extends Assert implements DialogManager {

	/** The command a button executes when it is clicked. */
	private static final String CLICK = "click";

	/** The open dialogs, the topmost last. */
	private final List<Dialog> _open = new ArrayList<>();

	/** The last question; closing it again does nothing. */
	private DialogHandle _question;

	private int _opened;

	@Override
	public DialogHandle openDialog(boolean closeOnBackdrop, ReactControl child,
			DialogResultHandler<Void> handler) {
		_opened++;
		Dialog dialog = new Dialog(child, handler);
		_open.add(dialog);
		return new DialogHandle() {
			@Override
			public void close(DialogResult<Void> result) {
				if (_open.remove(dialog)) {
					dialog.report(result);
				}
			}

			@Override
			public void setClosable(boolean closable) {
				// Always closable in these tests.
			}

			@Override
			public boolean isClosable() {
				return true;
			}
		};
	}

	@Override
	public DialogHandle openQuestion(ReactControl child, DialogResultHandler<Void> handler) {
		if (_question != null) {
			_question.close(DialogResult.cancelled());
		}
		_question = openDialog(false, child, handler);
		return _question;
	}

	@Override
	public void closeTopDialog(DialogResult<Void> result) {
		assertFalse("A dialog is open.", _open.isEmpty());
		_open.remove(_open.size() - 1).report(result);
	}

	@Override
	public void closeDialogsAbove(DialogHandle dialog) {
		throw new UnsupportedOperationException("Nothing is stacked in these tests.");
	}

	@Override
	public List<StateHandler> dirtyHandlers() {
		return List.of();
	}

	@Override
	public void closeAllDialogs(DialogResult<Void> result) {
		throw new UnsupportedOperationException("Nothing leaves the page in these tests.");
	}

	/** Number of dialogs opened so far. */
	public int opened() {
		return _opened;
	}

	/**
	 * Clicks the button with the given label in the topmost dialog.
	 */
	public void click(String label) {
		assertFalse("A dialog is open.", _open.isEmpty());
		ReactButtonControl button = findButton(_open.get(_open.size() - 1).content(), label);
		assertNotNull("The dialog offers '" + label + "'.", button);
		button.executeCommand(CLICK, Map.of());
	}

	private static ReactButtonControl findButton(ReactControl control, String label) {
		if (control instanceof ReactButtonControl button
			&& button.scriptingScalarState().containsValue(label)) {
			return button;
		}
		for (ReactControl child : control.displayedChildren()) {
			ReactButtonControl found = findButton(child, label);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	/** Whether a dialog is open. */
	public boolean isOpen() {
		return !_open.isEmpty();
	}

	/**
	 * Answers the question about unsaved changes by discarding them.
	 */
	public void discard() {
		click(Resources.getInstance().getString(I18NConstants.BUTTON_DISCARD));
	}

	/**
	 * Answers the question about unsaved changes by keeping them and giving the action up.
	 */
	public void cancel() {
		click(Resources.getInstance().getString(MessageButtonType.CANCEL.getButtonLabelKey()));
	}

	/**
	 * An open dialog.
	 *
	 * @param content
	 *        What the dialog displays.
	 * @param handler
	 *        Receives the result when the dialog is closed, may be {@code null}.
	 */
	private record Dialog(ReactControl content, DialogResultHandler<Void> handler) {

		void report(DialogResult<Void> result) {
			if (handler != null) {
				handler.onResult(result);
			}
		}
	}

}
