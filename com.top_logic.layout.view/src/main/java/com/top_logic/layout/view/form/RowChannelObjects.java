/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.function.Supplier;

import com.top_logic.layout.view.model.ChannelObjects;
import com.top_logic.layout.view.model.TreePlaces;
import com.top_logic.model.TLObject;

/**
 * {@link ChannelObjects} of a table that edits its rows in a {@link RowSetEditSession}: the
 * channels of the selection and of the displayed rows hold the stored objects of the rows, never
 * the buffers they are edited in.
 *
 * <p>
 * A row added in the running session has no stored object yet, so it is on none of the channels
 * until it is saved. An object on the channel - a stored object, whoever wrote it, or a buffer -
 * names the row the {@link RowArrangement#currentKey(Object) arrangement displays} for it.
 * </p>
 */
public class RowChannelObjects implements ChannelObjects {

	private final RowArrangement _arrangement;

	private final Supplier<RowSetEditSession> _session;

	/**
	 * Creates {@link RowChannelObjects}.
	 *
	 * @param arrangement
	 *        The arrangement of the rows, knowing their keys.
	 * @param session
	 *        The session the rows are edited in now, {@code null} outside one.
	 */
	public RowChannelObjects(RowArrangement arrangement, Supplier<RowSetEditSession> session) {
		_arrangement = arrangement;
		_session = session;
	}

	@Override
	public Object toChannel(Object key) {
		Object object = TLObjectOverlay.originalObject(TreePlaces.object(key));
		RowSetEditSession session = _session.get();
		if (session != null && object instanceof TLObject row && session.isAdded(row)) {
			return null;
		}
		return object;
	}

	@Override
	public Object fromChannel(Object channelObject) {
		return _arrangement.currentKey(channelObject);
	}

}
