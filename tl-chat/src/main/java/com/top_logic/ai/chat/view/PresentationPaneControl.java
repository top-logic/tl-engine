/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.ReactParam;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.StateHandler;
import com.top_logic.layout.view.element.ViewDetachment;

/**
 * React control of {@code <presentation-pane>}, the component {@code TLPresentationPane}.
 *
 * <p>
 * Shows the history of a {@link PresentationPane}: every step is a child control, all of them
 * mounted and the top one shown, so that going back shows a step exactly as it was left.
 * </p>
 *
 * <p>
 * A {@link PresentationPaneElement.Config#getDetachable() detachable} pane offers to open in a
 * browser window of its own ({@link #CMD_POP_OUT}). Detached, the pane in the main window
 * {@link #leave() shows nothing} until it {@link #comeBack() comes back}; the pane in the window
 * offers to go back ({@link #CMD_DOCK}), and its close button goes back as well.
 * </p>
 */
public class PresentationPaneControl extends ReactControl implements ViewDetachment.Place {

	private static final String REACT_MODULE = "TLPresentationPane";

	/**
	 * State: the steps of the history, bottom first, each with {@code id}, {@code kind}
	 * ({@code table}, {@code chart} or {@code form}), {@code title} and {@code control}; the last one
	 * is shown. Empty while the channel holds nothing.
	 */
	public static final String STEPS = "steps";

	/**
	 * State: whether the button opening the pane in a browser window of its own is shown.
	 */
	public static final String SHOW_POP_OUT = "showPopOut";

	/**
	 * State: whether the button bringing the pane back from the browser window of its own it is
	 * shown in is shown.
	 */
	public static final String SHOW_DOCK = "showDock";

	/**
	 * Command of the back button: returns to the step below, or closes the pane.
	 *
	 * @see #back()
	 */
	public static final String CMD_BACK = "back";

	/**
	 * Command of the close button: writes {@code null} to the channel.
	 *
	 * @see #close()
	 */
	public static final String CMD_CLOSE = "close";

	/**
	 * Command of the button opening the pane in a browser window of its own.
	 *
	 * @see #popOut(Map)
	 */
	public static final String CMD_POP_OUT = "popOut";

	/**
	 * Argument of {@link #CMD_POP_OUT}: the width of the pane in pixels, as it is displayed.
	 */
	public static final String ARG_WIDTH = "width";

	/**
	 * Argument of {@link #CMD_POP_OUT}: the height of the pane in pixels, as it is displayed.
	 */
	public static final String ARG_HEIGHT = "height";

	/**
	 * Command of the button bringing the pane back from its window.
	 *
	 * @see #dock()
	 */
	public static final String CMD_DOCK = "dock";

	private final ViewContext _context;

	private final ViewChannel _input;

	private final ViewChannel _detached;

	/**
	 * What the pane shows, {@code null} while it {@link #leave() left} for a window of its own.
	 */
	private PresentationPane _pane;

	private ViewDetachment _detachment;

	private Runnable _dockHandler;

	private Consumer<String> _titleListener;

	/**
	 * Creates a {@link PresentationPaneControl}.
	 *
	 * @param context
	 *        The context the steps are built in.
	 * @param input
	 *        The channel whose values the pane shows.
	 * @param detached
	 *        The channel to which the pane in the main window writes whether it is shown in a
	 *        window of its own; {@code null} for none.
	 */
	public PresentationPaneControl(ViewContext context, ViewChannel input, ViewChannel detached) {
		super(context, null, REACT_MODULE);
		_context = context;
		_input = input;
		_detached = detached;
		_pane = new PresentationPane(context, input, this, this::writeSteps);
		addCleanupAction(this::disposePane);
		writeSteps();
	}

	/**
	 * Offers to open the pane in a browser window of its own.
	 *
	 * @param detachment
	 *        The detachment of the pane in the main window; it is disposed with this control.
	 */
	public void setDetachment(ViewDetachment detachment) {
		_detachment = detachment;
		putState(SHOW_POP_OUT, Boolean.TRUE);
		addCleanupAction(detachment::dispose);
	}

	/**
	 * Offers to bring the pane back from the browser window of its own it is shown in.
	 *
	 * @param handler
	 *        Brings the pane back; called by the button and after the close button emptied the pane.
	 */
	public void setDockHandler(Runnable handler) {
		_dockHandler = handler;
		putState(SHOW_DOCK, Boolean.TRUE);
	}

	/**
	 * Sets what learns of the title of the step shown whenever the pane shows another one, e.g. the
	 * browser window the pane is shown in.
	 *
	 * @param listener
	 *        Called with the new title, {@code null} while the pane shows nothing; {@code null} for
	 *        none.
	 */
	public void setTitleListener(Consumer<String> listener) {
		_titleListener = listener;
	}

	/**
	 * Whether the pane shows anything.
	 */
	public boolean isOpen() {
		return _pane != null && _pane.isOpen();
	}

	/**
	 * The title of the step shown, {@code null} while the pane shows nothing.
	 */
	public String getTitle() {
		return _pane == null ? null : _pane.title();
	}

	/** Returns to the step below the top one, or closes the pane when there is none. */
	@ReactCommandHandler(CMD_BACK)
	public void back() {
		if (_pane == null) {
			return;
		}
		if (_dockHandler != null && !hasStepBelow()) {
			// Going back from the last step closes the pane, and with it its window.
			close();
			return;
		}
		_pane.back();
	}

	private boolean hasStepBelow() {
		return _pane.state().size() > 1;
	}

	/**
	 * Closes the pane: writes {@code null} to the channel. In a window of its own, the pane goes
	 * back to the main window as well.
	 */
	@ReactCommandHandler(CMD_CLOSE)
	public void close() {
		if (_dockHandler == null) {
			if (_pane != null) {
				_pane.close();
			}
			return;
		}
		// Neither is the window closed without the pane being emptied, nor the other way round.
		List<StateHandler> objections = _input.dirtyHandlers();
		if (!objections.isEmpty()) {
			throw new ChannelVetoException(new ArrayList<>(objections), this::close);
		}
		try {
			_dockHandler.run();
		} catch (ChannelVetoException ex) {
			throw ex.withContinuation(this::close);
		}
		_input.set(null);
	}

	/**
	 * Opens the pane in a browser window of its own, as large as it is displayed.
	 */
	@ReactCommandHandler(value = CMD_POP_OUT, technical = true, params = {
		@ReactParam(name = ARG_WIDTH, type = "number",
			description = "The width of the pane in pixels, as it is displayed."),
		@ReactParam(name = ARG_HEIGHT, type = "number",
			description = "The height of the pane in pixels, as it is displayed.") })
	public void popOut(Map<String, Object> arguments) {
		if (_detachment == null || _pane == null) {
			return;
		}
		_detachment.detach(pixels(arguments.get(ARG_WIDTH)), pixels(arguments.get(ARG_HEIGHT)));
	}

	private static int pixels(Object value) {
		return value instanceof Number number ? Math.max(0, Math.round(number.floatValue())) : 0;
	}

	/**
	 * Brings the pane back from the browser window of its own it is shown in.
	 */
	@ReactCommandHandler(value = CMD_DOCK, technical = true)
	public void dock() {
		if (_dockHandler != null) {
			_dockHandler.run();
		}
	}

	/**
	 * Tells the {@link PresentationPaneElement.Config#getDetached() detached} channel, which may
	 * refuse the move.
	 */
	@Override
	public void moving(boolean detached) {
		if (_detached != null) {
			_detached.set(Boolean.valueOf(detached));
		}
	}

	@Override
	public void leave() {
		disposePane();
		putState(STEPS, List.of());
	}

	@Override
	public void comeBack() {
		if (_pane != null) {
			return;
		}
		_pane = new PresentationPane(_context, _input, this, this::writeSteps);
		writeSteps();
	}

	private void disposePane() {
		PresentationPane pane = _pane;
		_pane = null;
		if (pane != null) {
			pane.dispose();
		}
	}

	private void writeSteps() {
		if (_pane == null) {
			// Called by the pane while it is built; the steps are written right after.
			return;
		}
		putState(STEPS, _pane.state());
		if (_titleListener != null) {
			_titleListener.accept(_pane.title());
		}
	}
}
