/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.control;

import com.top_logic.react.flow.data.Diagram;

import de.haumacher.msgbuf.graph.DefaultScope;
import de.haumacher.msgbuf.observer.Observable;

/**
 * {@link DefaultScope} the server and the client share a {@link Diagram} through.
 *
 * <p>
 * A patch contains the complete {@link Diagram#getSelection() selection} when it has changed, not the
 * single elements added and removed. Both sides change the selection: the server takes a refused
 * selection back, while the user may already click again. The positions of single elements in the
 * selection of the one side then say nothing about the selection of the other side.
 * </p>
 */
public class DiagramScope extends DefaultScope {

	/**
	 * Creates a {@link DiagramScope}.
	 *
	 * @param totalParticipants
	 *        See {@link DefaultScope#DefaultScope(int, int)}.
	 * @param participantId
	 *        See {@link DefaultScope#DefaultScope(int, int)}.
	 */
	public DiagramScope(int totalParticipants, int participantId) {
		super(totalParticipants, participantId);
	}

	@Override
	public void beforeAdd(Observable obj, String property, int index, Object element) {
		if (isSelection(obj, property)) {
			beforeSet(obj, property, null);
		} else {
			super.beforeAdd(obj, property, index, element);
		}
	}

	@Override
	public void afterRemove(Observable obj, String property, int index, Object element) {
		if (isSelection(obj, property)) {
			beforeSet(obj, property, null);
		} else {
			super.afterRemove(obj, property, index, element);
		}
	}

	private static boolean isSelection(Observable obj, String property) {
		return obj instanceof Diagram && Diagram.SELECTION__PROP.equals(property);
	}

}
