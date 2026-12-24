/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.form;

import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.view.form.AttributeRowSetBinding;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.layout.view.form.RowSetBinding;
import com.top_logic.layout.view.form.RowSetEditSession;
import com.top_logic.layout.view.form.RowSetEditor;
import com.top_logic.layout.view.form.RowSetOwner;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;

/**
 * A control editing a row set through a {@link RowSetEditor} without showing the rows, for tests
 * of the editing: it only counts the rows it is asked to show.
 */
public class RowSetProbe extends ReactStackControl {

	private final RowSetEditor _editor;

	/** The number of rows shown last, {@code -1} before the first presentation. */
	private int _shownRows = -1;

	/**
	 * Creates a {@link RowSetProbe} over a composition or plain reference of the form object.
	 *
	 * @see RowSetEditor#RowSetEditor(com.top_logic.layout.react.control.ReactControl,
	 *      RowSetEditor.Presentation, FormModel, RowSetBinding)
	 */
	public RowSetProbe(ReactContext context, FormModel form, String attribute) {
		this(context, form, new AttributeRowSetBinding(attribute));
	}

	/**
	 * Creates a {@link RowSetProbe} over the given binding of the form object.
	 *
	 * @see RowSetEditor#RowSetEditor(com.top_logic.layout.react.control.ReactControl,
	 *      RowSetEditor.Presentation, FormModel, RowSetBinding)
	 */
	public RowSetProbe(ReactContext context, FormModel form, RowSetBinding binding) {
		super(context, List.of());
		_editor = new RowSetEditor(this, new Counter(), form, binding);
	}

	/**
	 * Creates a {@link RowSetProbe} of a table editing its rows itself.
	 *
	 * @see RowSetEditor#RowSetEditor(com.top_logic.layout.react.control.ReactControl,
	 *      RowSetEditor.Presentation, RowSetOwner, RowSetBinding)
	 */
	public RowSetProbe(ReactContext context, RowSetOwner owner, RowSetBinding binding) {
		super(context, List.of());
		_editor = new RowSetEditor(this, new Counter(), owner, binding);
	}

	/**
	 * Creates a {@link RowSetProbe} displaying a running session.
	 *
	 * @see RowSetEditor#RowSetEditor(com.top_logic.layout.react.control.ReactControl,
	 *      RowSetEditor.Presentation, RowSetEditSession)
	 */
	public RowSetProbe(ReactContext context, RowSetEditSession session) {
		super(context, List.of());
		_editor = new RowSetEditor(this, new Counter(), session);
	}

	/**
	 * The editing of the rows.
	 */
	public RowSetEditor editor() {
		return _editor;
	}

	/**
	 * @see RowSetEditor#init()
	 */
	public void init() {
		_editor.init();
	}

	/**
	 * @see RowSetEditor#session()
	 */
	public RowSetEditSession session() {
		return _editor.session();
	}

	/**
	 * @see RowSetEditor#addRow()
	 */
	public TLObject addRow() {
		return _editor.addRow();
	}

	/**
	 * @see RowSetEditor#addRow(Consumer)
	 */
	public TLObject addRow(Consumer<TLObject> initializer) {
		return _editor.addRow(initializer);
	}

	/**
	 * @see RowSetEditor#addRowOfType(TLClass)
	 */
	public TLObject addRowOfType(TLClass type) {
		return _editor.addRowOfType(type);
	}

	/**
	 * @see RowSetEditor#createTypes()
	 */
	public List<TLClass> createTypes() {
		return _editor.createTypes();
	}

	/**
	 * @see RowSetEditor#removeRow(TLObject)
	 */
	public void removeRow(TLObject row) {
		_editor.removeRow(row);
	}

	/**
	 * @see RowSetEditor#removeRows(Collection)
	 */
	public void removeRows(Collection<? extends TLObject> rows) {
		_editor.removeRows(rows);
	}

	/**
	 * The number of rows shown last, {@code -1} before the first presentation.
	 */
	public int shownRows() {
		return _shownRows;
	}

	/**
	 * Counts the rows shown.
	 */
	private final class Counter implements RowSetEditor.Presentation {

		@Override
		public void buildContent(List<? extends TLObject> rows, boolean editMode) {
			_shownRows = rows.size();
		}

		@Override
		public void refreshRows() {
			_shownRows = _editor.fieldModel().getCurrentList().size();
		}
	}

}
