/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.overlay;

import java.io.IOException;
import java.io.StringWriter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ExternallyNamed;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.TeardownScope;
import com.top_logic.layout.react.state.SnackbarState;

/**
 * Transient notification message displayed at the bottom of the screen.
 *
 * <p>
 * Auto-dismisses after a configurable duration. Supports four {@link Variant variants} (info,
 * success, warning, error).
 * </p>
 *
 * <p>
 * One message is on screen at a time. A message arriving while one is shown waits until that one is
 * dismissed; messages are shown in arrival order, so a burst of notifications is read one after the
 * other instead of overwriting each other. Each message is shown with its own
 * {@link SnackbarState#GENERATION__PROP}, which restarts the client-side auto-dismiss timer and
 * identifies the message a {@link #DISMISS_COMMAND} refers to.
 * </p>
 */
public class ReactSnackbarControl extends ReactControl {

	private static final String REACT_MODULE = "TLSnackbar";

	/** The {@link ReactCommandHandler} that dismisses a shown snackbar. */
	public static final String DISMISS_COMMAND = "dismiss";

	/**
	 * The time in milliseconds to notice a message and to turn to it, the base of its display time.
	 *
	 * @see #READING_TIME_PER_CHARACTER
	 */
	public static final int DEFAULT_DURATION = 5000;

	/**
	 * The time in milliseconds to read one character of a message, about 1000 characters per minute.
	 *
	 * <p>
	 * The {@link SnackbarState#DURATION__PROP display time} of a message is the duration the snackbar
	 * was created with plus the time to read its text.
	 * </p>
	 */
	public static final int READING_TIME_PER_CHARACTER = 60;

	private static final Pattern HTML_TAG = Pattern.compile("<[^>]*>");

	/**
	 * The visual variant of a snackbar notification.
	 */
	public enum Variant implements ExternallyNamed {

		/** Informational notification. */
		INFO("info"),

		/** Success notification. */
		SUCCESS("success"),

		/** Warning notification. */
		WARNING("warning"),

		/** Error notification. */
		ERROR("error");

		private final String _externalName;

		Variant(String externalName) {
			_externalName = externalName;
		}

		@Override
		public String getExternalName() {
			return _externalName;
		}
	}

	/**
	 * A message waiting for its turn on the snackbar.
	 *
	 * @param message
	 *        The plain-text message, see {@link SnackbarState#MESSAGE_TEXT__PROP}.
	 * @param content
	 *        The HTML content taking precedence over the message, or <code>null</code> to display
	 *        the message, see {@link SnackbarState#CONTENT__PROP}.
	 * @param variant
	 *        The visual variant to display the message with.
	 */
	private record Message(String message, String content, Variant variant) {

		/** The number of characters the user has to read. */
		int length() {
			if (content != null) {
				return HTML_TAG.matcher(content).replaceAll("").length();
			}
			return message == null ? 0 : message.length();
		}
	}

	private Runnable _dismissHandler;

	/** Run once the snackbar goes off screen, see {@link #whenHidden(Runnable)}. */
	private final List<Runnable> _whenHidden = new ArrayList<>();

	private final int _duration;

	private int _generation;

	private final Deque<Message> _pending = new ArrayDeque<>();

	/**
	 * The message on screen, {@code null} while none is.
	 */
	private Message _current;

	/**
	 * Creates a snackbar control.
	 *
	 * @param message
	 *        The notification message.
	 * @param variant
	 *        The visual variant.
	 * @param dismissHandler
	 *        Called when the snackbar is dismissed.
	 */
	public ReactSnackbarControl(ReactContext context, String message, Variant variant, Runnable dismissHandler) {
		this(context, message, variant, DEFAULT_DURATION, dismissHandler);
	}

	/**
	 * Creates a snackbar control with custom duration.
	 *
	 * @param message
	 *        The notification message.
	 * @param variant
	 *        The visual variant.
	 * @param duration
	 *        Auto-dismiss delay in ms, without the {@link #READING_TIME_PER_CHARACTER time to read the
	 *        text}; 0 for messages that stay until they are dismissed.
	 * @param dismissHandler
	 *        Called when the snackbar is dismissed.
	 */
	public ReactSnackbarControl(ReactContext context, String message, Variant variant, int duration,
			Runnable dismissHandler) {
		super(context, null, REACT_MODULE);
		_dismissHandler = dismissHandler;
		_duration = duration;
		setMessage(message);
		setVariant(variant);
		putState(SnackbarState.DURATION__PROP, duration);
		hide();
		putState(SnackbarState.GENERATION__PROP, 0);
	}

	/**
	 * Sets the notification message.
	 */
	public void setMessage(String message) {
		putState(SnackbarState.MESSAGE_TEXT__PROP, message);
	}

	/**
	 * Sets the visual variant.
	 */
	public void setVariant(Variant variant) {
		putState(SnackbarState.VARIANT__PROP, variant.getExternalName());
	}

	/**
	 * Shows the snackbar with the current message, or queues it behind the message on screen.
	 */
	public void show() {
		enqueue(new Message(currentMessage(), currentContent(), currentVariant()));
	}

	/**
	 * Shows the snackbar with a new message, or queues it behind the message on screen.
	 *
	 * @param message
	 *        The new notification message.
	 */
	public void show(String message) {
		enqueue(new Message(message, null, currentVariant()));
	}

	/**
	 * Shows the snackbar with HTML content and a variant, or queues it behind the message on
	 * screen.
	 *
	 * @param htmlContent
	 *        The HTML content to display.
	 * @param variant
	 *        The visual variant.
	 */
	public void showHtml(String htmlContent, Variant variant) {
		enqueue(new Message(currentMessage(), htmlContent, variant));
	}

	/**
	 * Shows the given HTML content like {@link #showHtml(String, Variant)}, and returns the action
	 * taking it back.
	 *
	 * <p>
	 * Taking back a message on screen dismisses it, so that the next waiting message takes its
	 * place; a waiting message is dropped from the queue; a message already gone is left alone.
	 * </p>
	 *
	 * @return The action taking the message back.
	 */
	public Runnable showRetractableHtml(String htmlContent, Variant variant) {
		Message message = new Message(currentMessage(), htmlContent, variant);
		enqueue(message);
		return () -> retract(message);
	}

	private void retract(Message message) {
		if (_current == message) {
			dismissCurrent();
		} else {
			_pending.removeIf(waiting -> waiting == message);
		}
	}

	/**
	 * Displays the given message, or appends it to the queue while another one is on screen.
	 */
	private void enqueue(Message message) {
		if (isVisible()) {
			_pending.addLast(message);
		} else {
			display(message);
		}
	}

	/**
	 * Puts the given message on screen under a {@link SnackbarState#GENERATION__PROP} of its own.
	 */
	private void display(Message message) {
		_current = message;
		_generation++;
		Object tx = beginUpdate();
		putState(SnackbarState.MESSAGE_TEXT__PROP, message.message());
		putState(SnackbarState.CONTENT__PROP, message.content());
		putState(SnackbarState.VARIANT__PROP, message.variant().getExternalName());
		putState(SnackbarState.DURATION__PROP, displayTime(message));
		setVisible(true);
		putState(SnackbarState.GENERATION__PROP, _generation);
		commitUpdate(tx);
	}

	private int displayTime(Message message) {
		return _duration == 0 ? 0 : _duration + message.length() * READING_TIME_PER_CHARACTER;
	}

	private String currentMessage() {
		return (String) getState(SnackbarState.MESSAGE_TEXT__PROP);
	}

	private String currentContent() {
		return (String) getState(SnackbarState.CONTENT__PROP);
	}

	private Variant currentVariant() {
		String externalName = (String) getState(SnackbarState.VARIANT__PROP);
		for (Variant variant : Variant.values()) {
			if (variant.getExternalName().equals(externalName)) {
				return variant;
			}
		}
		return Variant.INFO;
	}

	private boolean isVisible() {
		return Boolean.TRUE.equals(getState(SnackbarState.VISIBLE__PROP));
	}

	/**
	 * The snackbar is seen only while it shows a message.
	 */
	@Override
	public boolean scriptingVisible() {
		return isVisible() && super.scriptingVisible();
	}

	private void setVisible(boolean visible) {
		putState(SnackbarState.VISIBLE__PROP, visible);
	}

	/**
	 * Hides the snackbar and drops the messages waiting for their turn.
	 *
	 * <p>
	 * Taking the snackbar off the screen ends the current series of notifications: a queued message
	 * only becomes visible when the message before it is dismissed, so a message kept in the queue
	 * of a hidden snackbar would wait for a dismiss that never arrives.
	 * </p>
	 */
	public void hide() {
		_pending.clear();
		_current = null;
		setVisible(false);

		List<Runnable> actions = new ArrayList<>(_whenHidden);
		_whenHidden.clear();
		TeardownScope.run(() -> actions.forEach(TeardownScope::run));
	}

	/**
	 * Runs the given action once, as soon as neither a message is on screen nor one waits for its turn.
	 *
	 * <p>
	 * A snackbar that is not displayed shows nothing to anybody, so the action is run at once.
	 * </p>
	 */
	public void whenHidden(Runnable action) {
		if (isAttached() && isVisible()) {
			_whenHidden.add(action);
		} else {
			action.run();
		}
	}

	/**
	 * Handles the dismiss command sent when the snackbar is dismissed (by timer or user).
	 *
	 * <p>
	 * The {@link DismissArguments#getGeneration() reported generation} prevents a stale dismiss
	 * (from a previous message that timed out) from hiding the message currently on screen.
	 * </p>
	 *
	 * <p>
	 * The message waiting next takes the place of the dismissed one right away, under a
	 * {@link SnackbarState#GENERATION__PROP} of its own. The dismiss handler runs only when no
	 * message is left: it is told that the snackbar has gone off screen, which is not the case while
	 * the queue still feeds it.
	 * </p>
	 */
	@ReactCommandHandler(value = DISMISS_COMMAND, technical = true)
	void handleDismiss(DismissArguments args) {
		Integer reported = args.getGeneration();
		int dismissGeneration = reported != null ? reported.intValue() : -1;
		if (dismissGeneration != _generation) {
			return;
		}
		dismissCurrent();
	}

	/**
	 * Takes the message on screen away: the message waiting next takes its place, or the snackbar
	 * goes off screen.
	 */
	private void dismissCurrent() {
		Message next = _pending.pollFirst();
		if (next != null) {
			display(next);
			return;
		}
		hide();
		_dismissHandler.run();
	}

	/**
	 * Takes the message off the snackbar, together with the messages waiting for their turn, when
	 * the snackbar is no longer displayed.
	 *
	 * <p>
	 * A message goes off screen when the client reports its display time over or the user dismisses
	 * it. A page that is left before - reloaded, or replaced by another page of the application -
	 * reports nothing, and the control tree of its window is detached instead (see
	 * {@link com.top_logic.layout.react.window.ReactWindowRegistry#windowUnloaded(String, String)}).
	 * A message kept visible then would be shown again by the next page displaying the tree,
	 * although it belongs to an action of the page that is gone. Messages given while the tree is
	 * detached are shown by the next page.
	 * </p>
	 */
	@Override
	protected void onDetach() {
		super.onDetach();
		if (isVisible()) {
			hide();
			_dismissHandler.run();
		}
	}

	/**
	 * Rendering-only state keys, omitted from the headless projection.
	 */
	@Override
	protected Set<String> scriptingPresentationKeys() {
		return presentationKeys(super.scriptingPresentationKeys(), SnackbarState.DURATION__PROP,
			SnackbarState.GENERATION__PROP, SnackbarState.VARIANT__PROP);
	}

	/**
	 * An {@link ErrorSink} that routes messages to this snackbar, mapping the severity to the
	 * corresponding {@link Variant}.
	 */
	public ErrorSink asErrorSink() {
		return new ErrorSink() {
			@Override
			public void showError(HTMLFragment content) {
				showHtml(renderToHtml(content), Variant.ERROR);
			}

			@Override
			public Runnable showRetractableError(HTMLFragment content) {
				return showRetractableHtml(renderToHtml(content), Variant.ERROR);
			}

			@Override
			public void showWarning(HTMLFragment content) {
				showHtml(renderToHtml(content), Variant.WARNING);
			}

			@Override
			public void showInfo(HTMLFragment content) {
				showHtml(renderToHtml(content), Variant.INFO);
			}

			@Override
			public void whenMessagesClosed(Runnable action) {
				whenHidden(action);
			}
		};
	}

	private static String renderToHtml(HTMLFragment fragment) {
		DisplayContext displayContext = DefaultDisplayContext.getDisplayContext();
		StringWriter buffer = new StringWriter();
		try {
			TagWriter out = new TagWriter(buffer);
			fragment.write(displayContext, out);
		} catch (IOException ex) {
			Logger.error("Failed to render snackbar message.", ex, ReactSnackbarControl.class);
		}
		return buffer.toString();
	}
}
