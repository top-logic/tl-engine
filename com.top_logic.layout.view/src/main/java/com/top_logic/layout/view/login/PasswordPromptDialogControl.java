/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.login;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.MessageButtons;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactPasswordInputControl;
import com.top_logic.layout.react.control.form.ReactTextInputControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.layout.ReactInsetControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DialogResult;
import com.top_logic.layout.react.control.overlay.ReactWindowControl;

/**
 * Builds and opens a dialog asking the user to enter a secret - a password or a one-time code - and
 * reports whether the entry was accepted.
 *
 * <p>
 * The dialog is a message, one input and the standard OK/Cancel pair, composed of the same React
 * controls a form is built from. The {@link EntryKind} decides the input: a masked one for a
 * password, a plain text input for a one-time code that is read off another device and typed in.
 * What "accepted" means is not decided here: the caller passes the check as a {@link Verifier}, so
 * the same prompt serves whatever needs a password or a code confirmed.
 * </p>
 *
 * <p>
 * A rejected entry leaves the dialog open with the input emptied and the reason the verifier gave
 * for the rejection shown under it, so the user can try again. Only an accepted entry reports
 * success; every other way of leaving the dialog - the cancel button, the window's close button,
 * Escape - reports a cancel, and exactly one of the two outcomes is reported.
 * </p>
 *
 * <p>
 * Besides the input, or instead of it, the dialog can offer further {@link Choice}s, one button
 * each: other ways of answering the same question, which confirm elsewhere - in a dialog of their
 * own, or in a browser window of their own - and close the prompt through the handle that
 * {@link #openDialog(ReactContext, DialogManager, String, String, String, EntryKind, Verifier, List,
 * Runnable, Runnable)} returns.
 * </p>
 */
public class PasswordPromptDialogControl {

	/**
	 * The check a password or code entered in the prompt has to pass.
	 */
	@FunctionalInterface
	public interface Verifier {

		/**
		 * Checks the entered password or code.
		 *
		 * @param password
		 *        The characters the user entered, which the dialog owns and clears once the check
		 *        has returned - a verifier keeping them must copy them.
		 * @return {@code null} if the entry is accepted, otherwise the reason for the rejection,
		 *         shown under the input.
		 */
		ResKey verify(char[] password);
	}

	/**
	 * What the user enters in the prompt, deciding the input that asks for it.
	 */
	public enum EntryKind {

		/** A password, entered in a masked input. */
		PASSWORD,

		/**
		 * A one-time code, entered in a plain text input: it is short-lived, read off another
		 * device, and the user checks what they typed against it.
		 */
		ONE_TIME_CODE;
	}

	/**
	 * A further way of answering the prompt, offered as a button besides the input.
	 *
	 * <p>
	 * Either a link opening a page in a browser window of its own (an external sign-in, whose
	 * answer arrives on a request of its own), or an action run on the server when the button is
	 * clicked (e.g. opening a dialog of its own on top of the prompt). Whatever the choice confirms
	 * is not seen by the prompt: the caller closes the prompt through the handle returned when it
	 * was opened.
	 * </p>
	 */
	public static final class Choice {

		private final String _label;

		private final ThemeImage _icon;

		private final String _url;

		private final Runnable _action;

		private Choice(String label, ThemeImage icon, String url, Runnable action) {
			_label = Objects.requireNonNull(label, "No label.");
			_icon = icon;
			_url = url;
			_action = action;
		}

		/**
		 * A choice opening the given URL in a browser window of its own.
		 *
		 * <p>
		 * The window is opened from the user's click on the button, which is what tells a browser
		 * that it is a window the user asked for.
		 * </p>
		 *
		 * @param label
		 *        The label of the button.
		 * @param icon
		 *        The icon of the button, <code>null</code> for none.
		 * @param url
		 *        The page to open.
		 */
		public static Choice link(String label, ThemeImage icon, String url) {
			return new Choice(label, icon, Objects.requireNonNull(url, "No URL."), null);
		}

		/**
		 * A choice running the given action on the server when its button is clicked.
		 *
		 * @param label
		 *        The label of the button.
		 * @param icon
		 *        The icon of the button, <code>null</code> for none.
		 * @param action
		 *        What the click does.
		 */
		public static Choice action(String label, ThemeImage icon, Runnable action) {
			return new Choice(label, icon, null, Objects.requireNonNull(action, "No action."));
		}

		/**
		 * The label of the button.
		 */
		public String getLabel() {
			return _label;
		}

		/**
		 * The icon of the button, <code>null</code> for none.
		 */
		public ThemeImage getIcon() {
			return _icon;
		}

		/**
		 * The page the button opens in a window of its own, <code>null</code> for a choice
		 * {@link #getAction() acting on the server}.
		 */
		public String getUrl() {
			return _url;
		}

		/**
		 * What a click on the button does on the server, <code>null</code> for a choice
		 * {@link #getUrl() opening a page}.
		 */
		public Runnable getAction() {
			return _action;
		}

		/**
		 * The button offering this choice.
		 */
		ReactButtonControl createButton(ReactContext context) {
			ReactButtonControl button;
			if (_url != null) {
				button = new ReactButtonControl(context, _label, ctx -> {});
				// The page gets a window of its own, so that the prompt stays and can be closed from
				// here once the answer has arrived.
				button.setNavigateUrl(_url);
				button.setNavigateNewWindow(true);
			} else {
				button = new ReactButtonControl(context, _label, ctx -> _action.run());
			}
			if (_icon != null) {
				button.setImage(_icon);
			}
			return button;
		}
	}

	/** Width of the prompt window. */
	private static final DisplayDimension WIDTH = DisplayDimension.px(420);

	/**
	 * Opens a dialog asking for a password, in a masked input.
	 *
	 * @see #openDialog(ReactContext, DialogManager, String, String, String, EntryKind, Verifier,
	 *      Runnable, Runnable)
	 */
	public static void openDialog(ReactContext context, DialogManager dialogManager, String title, String message,
			String fieldLabel, Verifier verifier, Runnable onVerified, Runnable onCancel) {
		openDialog(context, dialogManager, title, message, fieldLabel, EntryKind.PASSWORD, verifier, onVerified,
			onCancel);
	}

	/**
	 * Opens a dialog asking for a secret entry of the given kind.
	 *
	 * @see #openDialog(ReactContext, DialogManager, String, String, String, EntryKind, Verifier,
	 *      List, Runnable, Runnable)
	 */
	public static void openDialog(ReactContext context, DialogManager dialogManager, String title, String message,
			String fieldLabel, EntryKind kind, Verifier verifier, Runnable onVerified, Runnable onCancel) {
		openDialog(context, dialogManager, title, message, fieldLabel, kind, verifier, List.of(), onVerified,
			onCancel);
	}

	/**
	 * Opens a dialog asking for a secret entry of the given kind, or for one of the given choices.
	 *
	 * @param context
	 *        The React context.
	 * @param dialogManager
	 *        The dialog manager for opening and closing the dialog.
	 * @param title
	 *        The dialog window title.
	 * @param message
	 *        The explanation shown above the input, saying what the entry is asked for.
	 * @param fieldLabel
	 *        The label of the input.
	 * @param kind
	 *        What is entered, deciding the input that asks for it.
	 * @param verifier
	 *        Decides whether the entry is accepted, and why not. <code>null</code> for a dialog
	 *        without an input, offering only the given choices.
	 * @param choices
	 *        Further ways of answering, one button each, shown below the input.
	 * @param onVerified
	 *        Runs once the user has entered something the {@code verifier} accepts.
	 * @param onCancel
	 *        Runs when the user leaves the dialog without an accepted entry, through any path
	 *        (cancel button, the window's close button, Escape), unless the dialog was closed
	 *        through the returned handle before. May be {@code null}.
	 * @return Closes the dialog as answered by one of the choices, reporting neither outcome. May
	 *         be run from the thread of another request of the session, within the dialog's window's
	 *         interaction. Running it more than once, or after the dialog was left, does nothing.
	 */
	public static Runnable openDialog(ReactContext context, DialogManager dialogManager, String title,
			String message, String fieldLabel, EntryKind kind, Verifier verifier, List<Choice> choices,
			Runnable onVerified, Runnable onCancel) {
		// One-shot guard so exactly one outcome is reported, regardless of how the dialog is left:
		// every dismissal funnels through the result handler, which must not report a cancel for the
		// dialog the accepted entry or a choice has just closed. A choice may close the dialog from
		// another thread than the one opening it.
		AtomicBoolean settled = new AtomicBoolean();

		Runnable closeHandler = () -> dialogManager.closeTopDialog(DialogResult.cancelled());
		ReactWindowControl window = new ReactWindowControl(context, title, WIDTH, closeHandler);
		// A question and its answers have one size; nothing here is worth resizing.
		window.setResizable(false);

		List<ReactControl> content = new ArrayList<>();
		content.add(new ReactTextControl(context, message));
		AbstractFieldModel entry = null;
		if (verifier != null) {
			entry = new AbstractFieldModel(null);
			entry.setMandatory(true);
			entry.setNullable(false);

			ReactFormFieldControl input = createInput(context, entry, kind);
			// The chrome follows the field's error, so a rejected entry is drawn under the input.
			content.add(new ReactFormFieldChromeControl(context, fieldLabel, input));
		}
		for (Choice choice : choices) {
			content.add(choice.createButton(context));
		}
		// The window body is flush by design ("content owns its inset"), so the message and the field
		// are wrapped in a padded inset to match the padded header/footer.
		window.setChild(new ReactInsetControl(context, new ReactStackControl(context, content)));

		List<ReactControl> actions = new ArrayList<>();
		actions.add(MessageButtons.cancel(context, ctx -> {
			dialogManager.closeTopDialog(DialogResult.cancelled());
		}));
		if (verifier != null) {
			AbstractFieldModel model = entry;
			ReactButtonControl okButton = MessageButtons.ok(context, ctx -> {
				if (!accepted(model, verifier)) {
					return;
				}
				if (!settled.compareAndSet(false, true)) {
					return;
				}
				dialogManager.closeTopDialog(DialogResult.ok(null));
				onVerified.run();
			});
			// Confirming is the dialog's default action: primary-styled and Enter-bound, so a password
			// typed and confirmed with Enter submits.
			okButton.markAsDefault();
			actions.add(okButton);
		}
		window.setActions(actions);

		DialogHandle handle = dialogManager.openDialog(false, window, result -> {
			// Any dismissal that is not an accepted entry or a choice counts as cancel.
			if (settled.compareAndSet(false, true) && onCancel != null) {
				onCancel.run();
			}
		});
		return () -> {
			if (settled.compareAndSet(false, true)) {
				handle.close(DialogResult.ok(null));
			}
		};
	}

	/**
	 * The input asking for an entry of the given kind.
	 */
	private static ReactFormFieldControl createInput(ReactContext context, AbstractFieldModel model,
			EntryKind kind) {
		switch (kind) {
			case PASSWORD:
				return new ReactPasswordInputControl(context, model);
			case ONE_TIME_CODE:
				return new ReactTextInputControl(context, model);
		}
		throw new IllegalArgumentException("Unknown entry kind: " + kind);
	}

	/**
	 * Hands the entry to the verifier and reports its verdict, emptying the input and marking it
	 * with the reason for the rejection when the entry is not accepted.
	 */
	private static boolean accepted(AbstractFieldModel model, Verifier verifier) {
		Object value = model.getValue();
		char[] entered = value == null ? new char[0] : value.toString().toCharArray();
		ResKey rejection;
		try {
			rejection = verifier.verify(entered);
		} finally {
			Arrays.fill(entered, (char) 0);
		}
		if (rejection != null) {
			model.setValue(null);
			model.setError(rejection);
			return false;
		}
		return true;
	}

}
