/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.ViewMessages;
import com.top_logic.layout.view.model.AnyChangeObserver;

/**
 * The checks of the rights that the displays and inputs of an edit depend on, run after each commit:
 * those of a {@link FormControl} and all its parts, or those of a table editing its rows without a
 * form.
 *
 * <p>
 * The roles a right is granted by, and the state an approval rule reads, are no attribute values of
 * the displayed object: a change of any object may give or take the right. An edit therefore has one
 * observation of all changes (see {@link AnyChangeObserver}) that {@link #recheck() runs} the checks
 * of all its parts, instead of one for each of them.
 * </p>
 *
 * <p>
 * An input the user may not save any longer is dropped. The user is told once for all inputs dropped
 * by a recheck what was discarded and why.
 * </p>
 */
public final class RightsRecheck {

	private final ReactContext _context;

	private final List<BooleanSupplier> _checks = new ArrayList<>();

	private final DroppedInputs _dropped = new DroppedInputs();

	/**
	 * Creates a {@link RightsRecheck}.
	 *
	 * @param context
	 *        The context the user is told about dropped inputs in.
	 */
	public RightsRecheck(ReactContext context) {
		_context = context;
	}

	/**
	 * Adds a check: of the display of an attribute, see {@link AttributeModeTracker#recheckRights()},
	 * or of the edit of a set of rows, see {@link RowSetEditSession}.
	 *
	 * @param check
	 *        Compares the rights with those known before and reacts to a difference. Tells whether
	 *        the rights, or an input depending on them, changed. Records the inputs it drops in
	 *        {@link #dropped()}.
	 * @return Removes the check.
	 */
	Runnable follow(BooleanSupplier check) {
		_checks.add(check);
		return () -> _checks.remove(check);
	}

	/**
	 * Receives the inputs dropped by a check.
	 */
	DroppedInputs dropped() {
		return _dropped;
	}

	/**
	 * Runs all checks, and tells the user about the inputs dropped by them.
	 *
	 * @return Whether the rights, or an input depending on them, changed.
	 */
	public boolean recheck() {
		_dropped.clear();
		boolean changed = false;
		for (BooleanSupplier check : new ArrayList<>(_checks)) {
			// A display may be disposed by the reaction of the one enclosing it.
			if (_checks.contains(check)) {
				changed |= check.getAsBoolean();
			}
		}
		tellDropped();
		return changed;
	}

	/**
	 * Tells the user about the inputs {@link #dropped() dropped} since the last call.
	 */
	void tellDropped() {
		List<ResKey> dropped = _dropped.messages();
		_dropped.clear();
		if (!dropped.isEmpty()) {
			ViewMessages.warning(_context, I18NConstants.INPUT_DISCARDED, dropped);
		}
	}

}
