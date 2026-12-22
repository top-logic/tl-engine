/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.SelectFieldModel;
import com.top_logic.model.TLObject;

/**
 * {@link SelectFieldModel} by which the user chooses existing objects as new rows of a
 * {@link RowSetEditSession} whose binding {@link RowSetBinding.AddMode#CHOOSE chooses} its rows.
 *
 * <p>
 * The options are the {@link RowSetEditSession#choiceOptions() choice options} of the session:
 * the objects that are no rows now, computed anew each time they are asked for, i.e. when the list
 * of a select field opens. An object added in the running edit is not offered, one removed in it
 * is offered again; the options are reported as changed whenever the rows change.
 * </p>
 *
 * <p>
 * The value of the field is always empty: the rows are displayed elsewhere - by the table the field
 * adds rows to -, which shows them as far as the user may see them. Choosing objects adds them as
 * rows (see {@link RowSetEditSession#chooseRows(java.util.Collection)}) and empties the field
 * again. The field takes part in no save: the session holds the rows.
 * </p>
 */
public class RowChoiceFieldModel extends AbstractFieldModel
		implements SelectFieldModel, RowSetEditSession.Listener {

	private final RowSetEditSession _session;

	private final boolean _multiple;

	private final List<SelectOptionsListener> _optionsListeners = new CopyOnWriteArrayList<>();

	/**
	 * Creates a {@link RowChoiceFieldModel} and makes it follow the rows of the given session.
	 *
	 * @param session
	 *        The running session to choose rows for.
	 * @param multiple
	 *        Whether the row set takes several rows: the field chooses several objects at once.
	 *
	 * @see #dispose()
	 */
	public RowChoiceFieldModel(RowSetEditSession session, boolean multiple) {
		super(SelectionValues.value(List.of(), multiple));
		_session = session;
		_multiple = multiple;
		session.addListener(this);
	}

	@Override
	public List<?> getOptions() {
		return _session.choiceOptions();
	}

	@Override
	public boolean isMultiple() {
		return _multiple;
	}

	/**
	 * Not supported: the options are those of the session.
	 */
	@Override
	public void setOptions(List<?> options) {
		throw new UnsupportedOperationException("The options are the choice options of the row set.");
	}

	@Override
	public void addOptionsListener(SelectOptionsListener listener) {
		_optionsListeners.add(listener);
	}

	@Override
	public void removeOptionsListener(SelectOptionsListener listener) {
		_optionsListeners.remove(listener);
	}

	/**
	 * Adds the chosen objects as rows; the field stays empty.
	 */
	@Override
	public void setValue(Object value) {
		List<TLObject> chosen = new ArrayList<>();
		for (Object entry : SelectionValues.selection(value)) {
			if (entry instanceof TLObject object) {
				chosen.add(object);
			}
		}
		if (!chosen.isEmpty()) {
			_session.chooseRows(chosen);
			// The display that sent the choice shows the empty field again.
			fireValueChanged(value, getValue());
		}
	}

	@Override
	public void onRowsChanged(RowSetEditSession session) {
		for (SelectOptionsListener listener : _optionsListeners) {
			// Computed only when the list is opened.
			listener.onOptionsChanged(this, null);
		}
	}

	@Override
	public void onRowSetValidationChanged(RowSetEditSession session) {
		// The validation of the rows is displayed by the rows.
	}

	/**
	 * Stops following the rows of the session.
	 */
	public void dispose() {
		_session.removeListener(this);
	}

}
