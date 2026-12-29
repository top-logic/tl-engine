/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;

/**
 * Where a new row of a {@link RowSetEditSession} is created: in a reference of an object.
 *
 * <p>
 * The current user needs the right to create the row there, which decides whether adding a row is
 * offered, and which the save checks.
 * </p>
 *
 * @param container
 *        The object the row is created in, no editing buffer; {@code null} for a row that belongs to
 *        no object, see {@link #NONE}.
 * @param reference
 *        The reference of the container that receives the row, {@code null} without container.
 *
 * @see RowSetBinding#getRowPlace(TLObject)
 */
public record RowPlace(TLObject container, TLReference reference) {

	/** The place of a row that is created without a container. */
	public static final RowPlace NONE = new RowPlace(null, null);

}
