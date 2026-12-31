/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.overlay;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.ButtonTone;
import com.top_logic.layout.react.control.button.MessageButtonType;
import com.top_logic.layout.react.control.button.MessageButtons;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.layout.ReactInsetControl;

/**
 * Builds and opens a simple yes/no confirmation dialog composed of standard React controls.
 *
 * <p>
 * Shows a message with an affirmative and a declining button (defaulting to "Yes"/"No", but the
 * labels are configurable); the affirmative button is the dialog's primary action, drawn in the
 * tone of what it lets happen. The given {@code onConfirm} action runs only when the user confirms;
 * all other ways of closing the dialog (declining button, the window's close button, Escape,
 * backdrop) cancel without side effects.
 * </p>
 */
public class ConfirmDialogControl {

	/**
	 * Opens a yes/no confirmation dialog.
	 *
	 * @param context
	 *        The React context.
	 * @param dialogManager
	 *        The dialog manager for opening/closing the dialog.
	 * @param title
	 *        The dialog window title.
	 * @param message
	 *        The confirmation question shown in the dialog body.
	 * @param confirmLabel
	 *        The affirmative button label, or {@code null} for the standard "Yes" label.
	 * @param cancelLabel
	 *        The declining button label, or {@code null} for the standard "No" label.
	 * @param onConfirm
	 *        Runs when the user confirms (presses the affirmative button).
	 * @param onCancel
	 *        Runs when the user declines through any path (cancel button, the window's close button,
	 *        Escape, or backdrop). May be {@code null}.
	 * @param confirmTone
	 *        The tone of the affirmative button: {@link ButtonTone#DANGER} when confirming lets
	 *        something be destroyed, so that the answer reads as destructive. The button stays the
	 *        dialog's default (primary, Enter) either way.
	 */
	public static void openDialog(ReactContext context, DialogManager dialogManager, String title, String message,
			String confirmLabel, String cancelLabel, Runnable onConfirm, Runnable onCancel, ButtonTone confirmTone) {
		openDialog(context, dialogManager, title, message, false, confirmLabel, cancelLabel, onConfirm, onCancel,
			confirmTone);
	}

	/**
	 * Opens a yes/no confirmation dialog.
	 *
	 * @param context
	 *        The React context.
	 * @param dialogManager
	 *        The dialog manager for opening/closing the dialog.
	 * @param title
	 *        The dialog window title.
	 * @param message
	 *        The confirmation question shown in the dialog body.
	 * @param markInvisible
	 *        Whether the message names its invisible characters, see
	 *        {@link ReactTextControl#setMarkInvisible(boolean)}: for a question quoting a text of
	 *        another party.
	 * @param confirmLabel
	 *        The affirmative button label, or {@code null} for the standard "Yes" label.
	 * @param cancelLabel
	 *        The declining button label, or {@code null} for the standard "No" label.
	 * @param onConfirm
	 *        Runs when the user confirms (presses the affirmative button).
	 * @param onCancel
	 *        Runs when the user declines through any path (cancel button, the window's close button,
	 *        Escape, or backdrop). May be {@code null}.
	 * @param confirmTone
	 *        The tone of the affirmative button: {@link ButtonTone#DANGER} when confirming lets
	 *        something be destroyed, so that the answer reads as destructive. The button stays the
	 *        dialog's default (primary, Enter) either way.
	 */
	public static void openDialog(ReactContext context, DialogManager dialogManager, String title, String message,
			boolean markInvisible, String confirmLabel, String cancelLabel, Runnable onConfirm, Runnable onCancel,
			ButtonTone confirmTone) {
		// One-shot guard so a given cancel-or-confirm outcome fires exactly once, regardless of how
		// the dialog is dismissed (button, X, Escape, backdrop all funnel through the result handler).
		boolean[] confirmed = { false };

		Runnable closeHandler = () -> dialogManager.closeTopDialog(DialogResult.cancelled());

		ReactWindowControl window = new ReactWindowControl(context, title, DisplayDimension.px(450), closeHandler);
		// A question and two answers have one size; nothing here is worth resizing or maximizing.
		window.setResizable(false);
		// The window body is flush by design ("content owns its inset"), so a bare text would glue to
		// the edges - wrap it in a padded inset to match the padded header/footer.
		ReactTextControl text = new ReactTextControl(context, message);
		if (markInvisible) {
			text.setMarkInvisible(true);
		}
		window.setChild(new ReactInsetControl(context, text));

		List<ReactControl> actions = new ArrayList<>();
		actions.add(MessageButtons.button(context, MessageButtonType.NO, cancelLabel, ctx -> {
			dialogManager.closeTopDialog(DialogResult.cancelled());
		}));
		ReactButtonControl confirmButton = MessageButtons.button(context, MessageButtonType.YES, confirmLabel, ctx -> {
			confirmed[0] = true;
			dialogManager.closeTopDialog(DialogResult.ok(null));
			onConfirm.run();
		});
		// The affirmative action is the dialog's default: primary-styled and Enter-bound.
		confirmButton.markAsDefault();
		confirmButton.setTone(confirmTone);
		actions.add(confirmButton);
		window.setActions(actions);

		dialogManager.openDialog(false, window, result -> {
			// Any dismissal that is not the confirmed path counts as cancel.
			if (!confirmed[0] && onCancel != null) {
				onCancel.run();
			}
		});
	}
}
