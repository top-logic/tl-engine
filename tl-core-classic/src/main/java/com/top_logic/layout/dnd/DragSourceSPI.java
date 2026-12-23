/*
 * SPDX-FileCopyrightText: 2017 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.dnd;

import java.util.Collection;

import com.top_logic.basic.col.Maybe;
import com.top_logic.layout.Control;
import com.top_logic.layout.scripting.recorder.ref.ModelName;

/**
 * API for a {@link Control} that might operate as source of a drag-and-drop operation.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface DragSourceSPI {

	/**
	 * The source model from which the drag data is taken from.
	 * 
	 * @see DropEvent#getSource()
	 */
	Object getDragSourceModel();

	/**
	 * The view that displays the {@link #getDragData(String) drag data}.
	 * 
	 * <p>
	 * An object that only exists in this view, e.g. a tree node, can be named in the context of this
	 * view. The {@link #getDragSourceModel() source model} may be another object that is only given
	 * to the drop handler.
	 * </p>
	 * 
	 * @return By default the {@link #getDragSourceModel() source model}.
	 */
	default Object getDragContext() {
		return getDragSourceModel();
	}

	/**
	 * Resolves the client-side representation of the drag data to an element of the
	 * {@link #getDragSourceModel()}.
	 * 
	 * @param dataId
	 *        Client-side representation of the drag data.
	 * @return Server-side drag data, see {@link DropEvent#getData()}.
	 */
	Collection<?> getDragData(String dataId);

	/**
	 * Tries to create a {@link ModelName} for the object with the given client-side identifier.
	 * 
	 * @param dragSource
	 *        The value context in which the name is resolved, see {@link #getDragSourceModel()} and
	 *        {@link #getDragContext()}. May be <code>null</code>.
	 * @param dataId
	 *        Client-side representation of the drag data.
	 * 
	 * @return {@link ModelName} for the drag data or empty if no such name could be created.
	 */
	Maybe<? extends ModelName> getDragDataName(Object dragSource, String dataId);

}
