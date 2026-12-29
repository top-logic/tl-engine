/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.model;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

import com.top_logic.layout.react.control.calendar.CalendarViewControl;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.layout.view.channel.ViewChannel;

/**
 * {@link SelectionChannelBinding} for the selected event of a {@link CalendarViewControl}.
 *
 * <p>
 * The keys of the binding are the business objects of the events. A calendar knows the events of the
 * interval it displays only, and an object without an event there may well have one in another
 * interval: such an object stays the selection of the calendar, so that its event is highlighted once
 * the user navigates to it. Only a deleted object gives the selection up.
 * </p>
 *
 * <p>
 * An object whose event is {@link CalendarViewControl#isLocked(Object) locked} is taken off the
 * channel.
 * </p>
 */
public class CalendarSelectionBinding extends SelectionChannelBinding {

	private final CalendarViewControl _calendar;

	/**
	 * Creates a {@link CalendarSelectionBinding} and applies the channel's current value to the
	 * calendar.
	 *
	 * @param calendar
	 *        The control whose selection is bound.
	 * @param channel
	 *        The channel holding the selection.
	 */
	public CalendarSelectionBinding(CalendarViewControl calendar, ViewChannel channel) {
		super(channel);
		_calendar = calendar;

		calendar.setSelectionListener(this::eventSelected);

		attach();
	}

	private void eventSelected(Object businessObject) {
		selectionChanged(getSelectedKeys());
	}

	@Override
	protected Set<Object> getSelectedKeys() {
		Object selected = _calendar.getSelectedBusinessObject();
		return selected == null || DeletedObjects.isDeleted(selected)
			? Collections.emptySet()
			: Collections.singleton(selected);
	}

	@Override
	protected void displaySelection(Set<?> keys) {
		_calendar.setSelectedBusinessObject(keys.size() == 1 ? keys.iterator().next() : null);

		// The calendar reports no programmatic selection; reported here as the echo the base class
		// expects, so that it knows what the calendar displays.
		selectionChanged(getSelectedKeys());
	}

	@Override
	protected boolean canDisplaySeveral() {
		return false;
	}

	@Override
	protected Set<Object> refusedKeys(Set<Object> keys) {
		Set<Object> result = new LinkedHashSet<>();
		for (Object key : keys) {
			if (_calendar.isLocked(key)) {
				result.add(key);
			}
		}
		return result;
	}

	@Override
	protected void detach() {
		_calendar.setSelectionListener(null);
	}

}
