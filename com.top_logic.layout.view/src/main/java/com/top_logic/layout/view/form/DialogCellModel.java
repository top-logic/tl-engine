/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;

/**
 * The field of an attribute of a row edited in a table whose value is edited in a dialog, on a
 * level of its own on top of the {@link #getLevel() level} the row is edited in: the parts of a
 * composition (see {@link CompositionEditing}), or an attribute with a {@link TLAttributeView}, whose
 * view edits the row (see {@link com.top_logic.layout.view.element.AttributeViewEditing}).
 *
 * <p>
 * The objects of the value are read through the buffers of the {@link #getLevel() level} that edit
 * them, see {@link #readValue()}. A dialog that is open when the edit of the row ends - the field
 * is {@link #dispose() disposed} - is closed.
 * </p>
 */
public class DialogCellModel extends AttributeFieldModel {

	private final RowSetOwner _owner;

	private final EditLevel _level;

	private final boolean _valueEditable;

	/**
	 * Creates a {@link DialogCellModel}.
	 *
	 * @param row
	 *        The buffer of the row.
	 * @param part
	 *        The attribute of the row.
	 * @param owner
	 *        The owner of the row set the row belongs to.
	 * @param level
	 *        The level holding the buffer of the row.
	 * @param editable
	 *        Whether the value may be changed; otherwise it is displayed only.
	 */
	public DialogCellModel(TLObject row, TLStructuredTypePart part, RowSetOwner owner, EditLevel level,
			boolean editable) {
		super(row, part);
		_owner = owner;
		_level = level;
		_valueEditable = editable;
	}

	/**
	 * The owner of the row set the row belongs to, whose validation and announcements the edit in
	 * the dialog takes part in.
	 */
	public RowSetOwner getOwner() {
		return _owner;
	}

	/**
	 * The level holding the buffer of the row, the level the dialog edits on top of.
	 */
	public EditLevel getLevel() {
		return _level;
	}

	/**
	 * Whether the value may be changed: the field must be editable, and the user must be allowed to
	 * change the attribute.
	 */
	@Override
	public boolean isEditable() {
		return super.isEditable() && _valueEditable;
	}

	/**
	 * The value the buffer of the row holds, each object in it as it is
	 * {@link EditLevel#current(TLObject) edited} on the level of the row: a part that is a row of
	 * the same table shows the values entered in its cells, and the dialog edits on top of them.
	 */
	@Override
	protected Object readValue() {
		Object value = super.readValue();
		// The value of a computed attribute is read while the model is created, before the level is
		// known; it holds the row's own value then, as the value of any other attribute does.
		return _level == null ? value : _level.current(value);
	}

}
