/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.Objects;

import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;

/**
 * The field of a composition of a row edited in a table: its value is the list of the parts the
 * buffer of the row holds.
 *
 * <p>
 * The parts are read through the buffers of the {@link #getLevel() level} that edit them, see
 * {@link #readValue()}. The parts are edited in a dialog, on a level of its own on top of the {@link #getLevel() level}
 * the row is edited in, see {@link CompositionEditing}. A dialog that is open when the edit of the
 * row ends - the field is {@link #dispose() disposed} - is closed.
 * </p>
 */
public class CompositionCellModel extends AttributeFieldModel {

	private final RowSetOwner _owner;

	private final EditLevel _level;

	private final boolean _partsEditable;

	/**
	 * Creates a {@link CompositionCellModel}.
	 *
	 * @param row
	 *        The buffer of the row.
	 * @param part
	 *        The composition of the row.
	 * @param owner
	 *        The owner of the row set the row belongs to.
	 * @param level
	 *        The level holding the buffer of the row.
	 * @param editable
	 *        Whether the parts may be changed; otherwise they are displayed only.
	 */
	public CompositionCellModel(TLObject row, TLStructuredTypePart part, RowSetOwner owner, EditLevel level,
			boolean editable) {
		super(row, part);
		_owner = owner;
		_level = level;
		_partsEditable = editable;
	}

	/**
	 * The owner of the row set the row belongs to, whose validation and announcements the edit of
	 * the parts takes part in.
	 */
	public RowSetOwner getOwner() {
		return _owner;
	}

	/**
	 * The level holding the buffer of the row, the level the dialog editing the parts edits on top
	 * of.
	 */
	public EditLevel getLevel() {
		return _level;
	}

	/**
	 * Whether the parts may be changed: the field must be editable, and the user must be allowed to
	 * change the composition.
	 */
	@Override
	public boolean isEditable() {
		return super.isEditable() && _partsEditable;
	}

	/**
	 * The parts the buffer of the row holds, each as it is {@link EditLevel#current(TLObject)
	 * edited} on the level of the row: a part that is a row of the same table shows the values
	 * entered in its cells, and the dialog edits on top of them.
	 */
	@Override
	protected Object readValue() {
		return _level.current(super.readValue());
	}

	/**
	 * Objects shown as they are edited in their buffers are no stored value.
	 */
	@Override
	protected boolean holdsStoredValue() {
		return super.holdsStoredValue() && Objects.equals(super.readValue(), readValue());
	}

}
