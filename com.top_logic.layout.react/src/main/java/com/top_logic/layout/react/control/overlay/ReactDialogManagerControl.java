/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.overlay;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.TeardownScope;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.dirty.DirtyChannel;
import com.top_logic.layout.react.dirty.StateHandler;

/**
 * Manages a stack of modal dialogs that are rendered as overlays on top of the application.
 *
 * <p>
 * This control is embedded in the {@link com.top_logic.layout.react.control.nav.ReactAppShellControl
 * app shell} and provides the {@link DialogManager} API for opening and closing dialogs
 * dynamically. Each dialog is a {@link ReactDialogControl} wrapping a content child.
 * </p>
 *
 * <p>
 * State:
 * </p>
 * <ul>
 * <li>{@link #DIALOGS} - list of dialog child descriptors (managed internally)</li>
 * </ul>
 */
public class ReactDialogManagerControl extends ReactControl implements DialogManager {

	private static final String REACT_MODULE = "TLDialogManager";

	/** Client state field holding the stack of open dialogs, bottom-most first. */
	public static final String DIALOGS = "dialogs";

	private final List<DialogEntry> _stack = new ArrayList<>();

	/** The dialog opened by the last {@link #openQuestion(ReactControl, DialogResultHandler)}. */
	private DialogEntry _question;

	/**
	 * Creates a dialog manager control.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 */
	public ReactDialogManagerControl(ReactContext context) {
		super(context, null, REACT_MODULE);
		putState(DIALOGS, List.of());
		context.getSSEQueue().setDialogManager(this);
	}

	@Override
	public DialogHandle openDialog(boolean closeOnBackdrop, ReactControl child,
			DialogResultHandler<Void> handler) {
		return openDialog(closeOnBackdrop, child, null, handler);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Dismissing the dialog - Escape outside its content, a click on its backdrop - is
	 * {@link #dismissTopDialog() checked for unsaved changes} in the given channel.
	 * </p>
	 */
	@Override
	public DialogHandle openDialog(boolean closeOnBackdrop, ReactControl child, DirtyChannel dirtyChannel,
			DialogResultHandler<Void> handler) {
		return open(closeOnBackdrop, child, dirtyChannel, handler);
	}

	private DialogEntry open(boolean closeOnBackdrop, ReactControl child, DirtyChannel dirtyChannel,
			DialogResultHandler<Void> handler) {
		ReactContext ctx = getReactContext();

		ReactDialogControl dialog = new ReactDialogControl(ctx, closeOnBackdrop, this::dismissTopDialog);
		dialog.setChild(child);
		dialog.open();

		DialogEntry entry = new DialogEntry(dialog, dirtyChannel, handler);
		_stack.add(entry);
		patchDialogsState();

		if (isAttached()) {
			// An opened dialog is displayed right away, so it must not stay detached: its content
			// contributes to the display (e.g. a form adding its commands to the dialog's button bar)
			// only while attached.
			dialog.attach();
		}

		return entry;
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The dialog of the former question stays displayed and shows the new one. Closing it and opening
	 * another one would show both to the user, while the former one fades out.
	 * </p>
	 */
	@Override
	public DialogHandle openQuestion(ReactControl child, DialogResultHandler<Void> handler) {
		DialogEntry former = _question;
		boolean replace = former != null && former.isClosable() && !_stack.isEmpty()
			&& _stack.get(_stack.size() - 1) == former;
		if (!replace) {
			_question = open(false, child, null, handler);
			return _question;
		}
		return replaceQuestion(former, child, handler);
	}

	/**
	 * Cancels the given topmost question, and shows the given one in its dialog.
	 */
	private DialogEntry replaceQuestion(DialogEntry former, ReactControl child, DialogResultHandler<Void> handler) {
		ReactDialogControl dialog = former.dialog();
		// The handler finds the question closed, as with every other close.
		_stack.remove(former);
		boolean cancelled = false;
		try {
			former.handler().onResult(DialogResult.cancelled());
			cancelled = true;
		} finally {
			if (!cancelled) {
				TeardownScope.run(() -> {
					dialog.cleanupTree();
					patchDialogsState();
				});
			}
		}
		DialogEntry result = new DialogEntry(dialog, null, handler);
		TeardownScope.run(() -> {
			dialog.replaceChild(child);
			_stack.add(result);
			_question = result;
			patchDialogsState();
		});
		return result;
	}

	@Override
	public void dismissTopDialog() {
		if (_stack.isEmpty()) {
			return;
		}
		DialogEntry top = _stack.get(_stack.size() - 1);
		if (!top.isClosable()) {
			return;
		}
		DirtyChannel dirtyChannel = top.dirtyChannel();
		if (dirtyChannel != null && dirtyChannel.hasDirtyHandlers()) {
			throw new ChannelVetoException(dirtyChannel.getDirtyHandlers(),
				() -> closeDialog(top, DialogResult.cancelled()));
		}
		closeDialog(top, DialogResult.cancelled());
	}

	@Override
	public void closeTopDialog(DialogResult<Void> result) {
		if (_stack.isEmpty()) {
			return;
		}
		closeDialog(_stack.get(_stack.size() - 1), result);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The dialogs above are closed top-down, stopping at the first one that is not
	 * {@link DialogHandle#isClosable() closable}: that dialog and everything it hides stay open.
	 * </p>
	 */
	@Override
	public void closeDialogsAbove(DialogHandle dialog) {
		int index = _stack.indexOf(dialog);
		if (index < 0) {
			return;
		}
		TeardownScope.run(() -> {
			while (_stack.size() > index + 1) {
				DialogEntry top = _stack.get(_stack.size() - 1);
				if (!top.isClosable()) {
					break;
				}
				_stack.remove(_stack.size() - 1);
				top.dialog().cleanupTree();
				top.handler().onResult(DialogResult.cancelled());
			}
			patchDialogsState();
		});
	}

	@Override
	public List<StateHandler> dirtyHandlers() {
		return CoveringDialogs.ofPage(this).dirtyHandlers();
	}

	@Override
	public List<? extends DialogHandle> openDialogs() {
		return List.copyOf(_stack);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Each closed dialog's handler is called once it is removed from the stack, as when it is closed
	 * by itself.
	 * </p>
	 */
	@Override
	public void closeAllDialogs(DialogResult<Void> result) {
		TeardownScope.run(() -> {
			boolean closed = false;
			while (!_stack.isEmpty()) {
				DialogEntry top = _stack.get(_stack.size() - 1);
				if (!top.isClosable()) {
					break;
				}
				_stack.remove(_stack.size() - 1);
				top.dialog().cleanupTree();
				top.handler().onResult(result);
				closed = true;
			}
			if (closed) {
				patchDialogsState();
			}
		});
	}

	/**
	 * Closes the given dialog together with all dialogs stacked on top of it.
	 *
	 * <p>
	 * The close is refused as a whole while the given dialog or any dialog above it is not
	 * {@link DialogHandle#isClosable() closable}: nothing is closed and no result handler is called.
	 * A dialog is only ever closed together with everything covering it, so a dialog that must stay
	 * open also keeps the ones below it open.
	 * </p>
	 *
	 * @param entry
	 *        The dialog to close.
	 * @param result
	 *        The result to pass to the dialog's handler.
	 */
	private void closeDialog(DialogEntry entry, DialogResult<Void> result) {
		int index = _stack.indexOf(entry);
		if (index < 0) {
			return;
		}
		if (!allClosableFrom(index)) {
			return;
		}

		TeardownScope.run(() -> {
			// Cascade: close all dialogs above the target (top-down).
			while (_stack.size() > index + 1) {
				DialogEntry top = _stack.remove(_stack.size() - 1);
				top.dialog().cleanupTree();
				top.handler().onResult(DialogResult.cancelled());
			}

			// Close the target dialog.
			_stack.remove(index);
			entry.dialog().cleanupTree();
			patchDialogsState();
			entry.handler().onResult(result);
		});
	}

	/**
	 * Whether the dialog at the given stack position and every dialog above it is
	 * {@link DialogHandle#isClosable() closable}.
	 */
	private boolean allClosableFrom(int index) {
		for (int n = index, size = _stack.size(); n < size; n++) {
			if (!_stack.get(n).isClosable()) {
				return false;
			}
		}
		return true;
	}

	private void patchDialogsState() {
		List<ReactControl> dialogs = _stack.stream()
			.map(DialogEntry::dialog)
			.collect(Collectors.toList());
		putState(DIALOGS, dialogs);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * A modal dialog is not a page: opening it, switching its tabs and closing it leave the address
	 * of the page it is shown on as it is.
	 * </p>
	 */
	@Override
	public boolean isContentOutsidePage() {
		return true;
	}

	@Override
	protected void cleanupChildren() {
		super.cleanupChildren();
		_stack.clear();
	}

	/**
	 * One open dialog, serving as the {@link DialogHandle} its opener addresses it by.
	 */
	private final class DialogEntry implements DialogHandle {

		private final ReactDialogControl _dialog;

		private final DirtyChannel _dirtyChannel;

		private final DialogResultHandler<Void> _handler;

		DialogEntry(ReactDialogControl dialog, DirtyChannel dirtyChannel, DialogResultHandler<Void> handler) {
			_dialog = dialog;
			_dirtyChannel = dirtyChannel;
			_handler = handler;
		}

		/**
		 * The channel the dialog's content reports its unsaved changes to, {@code null} if none.
		 */
		DirtyChannel dirtyChannel() {
			return _dirtyChannel;
		}

		ReactDialogControl dialog() {
			return _dialog;
		}

		DialogResultHandler<Void> handler() {
			return _handler;
		}

		@Override
		public void close(DialogResult<Void> result) {
			closeDialog(this, result);
		}

		@Override
		public void setClosable(boolean closable) {
			_dialog.setClosable(closable);
		}

		@Override
		public boolean isClosable() {
			return _dialog.isClosable();
		}

		@Override
		public List<StateHandler> dirtyHandlers() {
			return _dirtyChannel == null ? List.of() : List.copyOf(_dirtyChannel.getDirtyHandlers());
		}
	}

}
