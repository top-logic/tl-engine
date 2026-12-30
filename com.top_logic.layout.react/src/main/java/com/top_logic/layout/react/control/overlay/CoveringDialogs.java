/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.overlay;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.layout.react.dirty.StateHandler;

/**
 * The open dialogs covering a place of the display: all dialogs for the page, the ones stacked above
 * it for a dialog.
 *
 * <p>
 * Whoever leads the user to such a place has to close them, since what is displayed there could
 * otherwise neither be seen nor used. Their unsaved changes are then asked about in one question
 * together with the ones of the place itself, see
 * {@link #dirtyHandlersWith(Collection)}.
 * </p>
 *
 * <p>
 * Every method answers for the dialogs that are open when it is called.
 * </p>
 */
public final class CoveringDialogs {

	private final DialogManager _manager;

	private final DialogHandle _place;

	private CoveringDialogs(DialogManager manager, DialogHandle place) {
		_manager = manager;
		_place = place;
	}

	/**
	 * The dialogs covering the page, i.e. all open dialogs.
	 */
	public static CoveringDialogs ofPage(DialogManager manager) {
		return new CoveringDialogs(manager, null);
	}

	/**
	 * The dialogs stacked above the given one.
	 *
	 * @param dialog
	 *        The dialog to be displayed, {@code null} for the page below all dialogs.
	 */
	public static CoveringDialogs of(DialogManager manager, DialogHandle dialog) {
		return new CoveringDialogs(manager, dialog);
	}

	/**
	 * The covering dialogs, bottom-most first. None where the covered dialog is no longer open.
	 */
	private List<? extends DialogHandle> dialogs() {
		List<? extends DialogHandle> open = _manager.openDialogs();
		if (_place == null) {
			return open;
		}
		int index = open.indexOf(_place);
		return index < 0 ? List.of() : open.subList(index + 1, open.size());
	}

	/**
	 * Whether no dialog covers the place.
	 */
	public boolean isEmpty() {
		return dialogs().isEmpty();
	}

	/**
	 * Whether every covering dialog is {@link DialogHandle#isClosable() closable} right now, so that
	 * {@link #close()} uncovers the place.
	 */
	public boolean isClosable() {
		return dialogs().stream().allMatch(DialogHandle::isClosable);
	}

	/**
	 * The handlers of the unsaved changes in the covering dialogs, bottom-most dialog first, each
	 * handler once.
	 */
	public List<StateHandler> dirtyHandlers() {
		Set<StateHandler> result = new LinkedHashSet<>();
		for (DialogHandle dialog : dialogs()) {
			result.addAll(dialog.dirtyHandlers());
		}
		return List.copyOf(result);
	}

	/**
	 * Everything to ask the user about before the dialogs are closed: the {@link #dirtyHandlers()} of
	 * the dialogs, and the given ones after them, each handler once - also one of a dialog that is
	 * bound to the place below and therefore reported by both.
	 *
	 * @param further
	 *        The handlers of the unsaved changes outside of the dialogs that are given up as well.
	 */
	public Set<StateHandler> dirtyHandlersWith(Collection<? extends StateHandler> further) {
		Set<StateHandler> result = new LinkedHashSet<>(dirtyHandlers());
		result.addAll(further);
		return result;
	}

	/**
	 * Closes the covering dialogs top-down with {@link DialogResult#cancelled()}, whether they hold
	 * input or not.
	 *
	 * <p>
	 * Closing stops at the first dialog that is not {@link DialogHandle#isClosable() closable}.
	 * </p>
	 */
	public void close() {
		if (_place == null) {
			_manager.closeAllDialogs(DialogResult.cancelled());
		} else {
			_manager.closeDialogsAbove(_place);
		}
	}

}
