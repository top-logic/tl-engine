/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.element.model.copy.CopyOperation;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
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
	 * A copy of the given parts for the row of this field, as a value of the field: each part is
	 * copied with the parts nested in it, see {@link CopyOperation}.
	 *
	 * <p>
	 * The copies are new (transient) objects, created in the buffer of the row for the composition
	 * of this field. Set as value of the field, they replace the parts of the row as the parts a
	 * user creates in the dialog of the composition do: they are stored as parts of the row when
	 * the form is saved, and the former parts of the row are deleted; they are dropped when the
	 * edit is cancelled. A reference within the copied parts to another copied part refers to its
	 * copy.
	 * </p>
	 *
	 * <p>
	 * The parts are copied as they are edited on the {@link #getLevel() level} of the row: a part
	 * that is edited in a buffer of the level - a part changed in the dialog of the composition, a
	 * part that is a row of the same table - is copied with the values of the buffer, also where it
	 * is nested in another part, see {@link CopyOperation#setValueSource(java.util.function.Function)}.
	 * Like a read in TL-Script, an attribute of a stored part the current user may not read is
	 * copied as empty value.
	 * </p>
	 *
	 * @param parts
	 *        The parts to copy: a collection of parts, a single part, or {@code null}.
	 * @return The copies, in the form of the given value: a list or a set of copies, a single copy,
	 *         or {@code null}.
	 */
	public Object copyParts(Object parts) {
		CopyOperation operation = CopyOperation.initial()
			.setTransient(Boolean.TRUE)
			.withSecurity(Boolean.TRUE)
			.setValueSource(_level::current);
		operation.setContext((TLObject) getObject(), (TLReference) getPart());
		Object result;
		if (parts instanceof Collection<?> collection) {
			List<Object> copies = new ArrayList<>(collection.size());
			for (Object part : collection) {
				copies.add(copyPart(operation, part));
			}
			result = collection instanceof Set<?> ? new LinkedHashSet<>(copies) : copies;
		} else {
			result = copyPart(operation, parts);
		}
		operation.finish();
		return result;
	}

	private static Object copyPart(CopyOperation operation, Object part) {
		return part instanceof TLObject object ? operation.copyReference(object) : part;
	}

}
