/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.overlay;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.MessageButtons;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.layout.ReactInsetControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.util.Resources;

/**
 * Builds and opens a dirty-check confirmation dialog composed of standard React controls.
 *
 * <p>
 * Uses {@link ReactWindowControl} for the visual frame with {@link ReactButtonControl}s in the
 * footer. The dialog asks the user whether to save, discard, or cancel when navigating away from
 * dirty forms. The "save" option is offered only when every handler {@link #canSave(List) can save}.
 * </p>
 */
public class DirtyConfirmDialogControl {

	/**
	 * Asks the user about the unsaved changes the given refusal names.
	 *
	 * <p>
	 * Nothing is asked in a window that shows no dialogs; the refused action is not performed then.
	 * </p>
	 *
	 * @param context
	 *        The React context of the control whose action was refused.
	 * @param veto
	 *        The refusal. Its {@link ChannelVetoException#getContinuation() continuation} runs once
	 *        the changes are saved or discarded, its {@link ChannelVetoException#getRollback()
	 *        rollback} if the user cancels.
	 */
	public static void openDialog(ReactContext context, ChannelVetoException veto) {
		DialogManager dialogManager = context.getDialogManager();
		if (dialogManager == null) {
			Logger.warn("No DialogManager available for dirty-check dialog.", DirtyConfirmDialogControl.class);
			return;
		}
		openDialog(context, dialogManager, veto.getDirtyHandlers(), veto.getContinuation(), veto.getRollback());
	}

	/**
	 * Opens a dirty-check confirmation dialog.
	 *
	 * <p>
	 * A former confirmation the user has not answered yet is cancelled, see
	 * {@link DialogManager#openQuestion(ReactControl, DialogResultHandler)}.
	 * </p>
	 *
	 * @param context
	 *        The React context.
	 * @param dialogManager
	 *        The dialog manager for opening/closing the dialog.
	 * @param dirtyHandlers
	 *        The dirty state handlers.
	 * @param continuation
	 *        The action to execute after save/discard.
	 * @param rollback
	 *        Optional action to revert optimistic UI changes on cancel (e.g. table selection
	 *        rollback), or {@code null}.
	 *
	 * @see #openQuestion(ReactContext, DialogManager, List, Runnable, Runnable)
	 */
	public static void openDialog(ReactContext context, DialogManager dialogManager,
			List<? extends StateHandler> dirtyHandlers, Runnable continuation, Runnable rollback) {
		openQuestion(context, dialogManager, dirtyHandlers, continuation, rollback);
	}

	/**
	 * Opens a dirty-check confirmation dialog that the caller can close again without an answer.
	 *
	 * @return The handle of the opened confirmation.
	 *
	 * @see #openDialog(ReactContext, DialogManager, List, Runnable, Runnable)
	 */
	public static DialogHandle openQuestion(ReactContext context, DialogManager dialogManager,
			List<? extends StateHandler> dirtyHandlers, Runnable continuation, Runnable rollback) {
		Resources resources = Resources.getInstance();

		String title = resources.getString(I18NConstants.DIRTY_CONFIRM_TITLE);
		String message = resources.getString(I18NConstants.DIRTY_CONFIRM_MESSAGE);

		boolean canSave = canSave(dirtyHandlers);

		// Body: message text + list of dirty handler descriptions.
		List<ReactControl> bodyChildren = new ArrayList<>();
		bodyChildren.add(new ReactTextControl(context, message));
		for (StateHandler handler : dirtyHandlers) {
			bodyChildren.add(new ReactTextControl(context, "\u2022 " + label(handler)));
		}
		// The window body is flush, so the content brings its own inset.
		ReactInsetControl body = new ReactInsetControl(context, new ReactStackControl(context, bodyChildren));

		// Close handler for window X button — delegates to DialogManager (result handler does rollback).
		Runnable closeHandler = () -> dialogManager.closeTopDialog(DialogResult.cancelled());

		// Window chrome.
		ReactWindowControl window = new ReactWindowControl(context, title,
			DisplayDimension.px(550), closeHandler);
		window.setResizable(true);
		window.setChild(body);

		// Footer action buttons using MessageButtons for consistent icons.
		List<ReactControl> actions = new ArrayList<>();

		actions.add(MessageButtons.cancel(context, ctx -> {
			dialogManager.closeTopDialog(DialogResult.cancelled());
		}));

		actions.add(MessageButtons.discard(context, ctx -> {
			for (StateHandler handler : dirtyHandlers) {
				handler.executeDiscard();
			}
			dialogManager.closeTopDialog(DialogResult.ok(null));
			continuation.run();
		}));

		if (canSave) {
			actions.add(MessageButtons.save(context, ctx -> {
				for (StateHandler handler : dirtyHandlers) {
					handler.executeSave();
				}
				dialogManager.closeTopDialog(DialogResult.ok(null));
				continuation.run();
			}));
		}

		window.setActions(actions);

		// Open via DialogManager. The result handler runs rollback on cancel — this covers ALL
		// cancel paths: Cancel button, X button, Escape key, and backdrop click.
		return dialogManager.openQuestion(window, result -> {
			if (result.isCancelled() && rollback != null) {
				rollback.run();
			}
		});
	}

	/**
	 * The entry naming the given handler in the confirmation.
	 *
	 * @param handler
	 *        A handler holding unsaved changes.
	 * @return The handler's {@link StateHandler#getDescription() description}, or
	 *         {@link I18NConstants#DIRTY_CONFIRM_UNNAMED} for a handler describing itself with no
	 *         text, so that no entry of the list is empty.
	 */
	public static String label(StateHandler handler) {
		String description = handler.getDescription();
		if (StringServices.isEmpty(description)) {
			return Resources.getInstance().getString(I18NConstants.DIRTY_CONFIRM_UNNAMED);
		}
		return description;
	}

	/**
	 * Whether the confirmation about the given handlers offers to save their changes.
	 *
	 * @param dirtyHandlers
	 *        The handlers holding unsaved changes.
	 * @return Whether every handler {@link StateHandler#canSave() can save its changes itself} and
	 *         none {@link StateHandler#hasErrors() has errors} preventing it.
	 */
	public static boolean canSave(List<? extends StateHandler> dirtyHandlers) {
		return dirtyHandlers.stream().allMatch(handler -> handler.canSave() && !handler.hasErrors());
	}
}
