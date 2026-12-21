/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.react;

import java.util.Objects;
import java.util.function.Function;

import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;

/**
 * Makes a {@link TLScriptEditorReactControl} follow the {@link FieldModel} of a script: the editor
 * shows the source of the script, or the {@link FieldModel#getRejectedInput() text the field has
 * rejected} until it is corrected.
 */
class ScriptFieldListener implements FieldModelListener {

	private final FieldModel _model;

	private final Function<Object, String> _source;

	private final TLScriptEditorReactControl _editor;

	private final boolean _editable;

	private Object _shownInput;

	private ScriptFieldListener(FieldModel model, Function<Object, String> source,
			boolean editable, TLScriptEditorReactControl editor) {
		_model = model;
		_source = source;
		_editable = editable;
		_editor = editor;
		_shownInput = model.getRejectedInput();
	}

	/**
	 * Lets the given editor, created with the {@link #text(FieldModel, Function) text} of the given
	 * field, follow the field until it is disposed.
	 *
	 * @param source
	 *        The source text of a value of the field.
	 * @param editable
	 *        Whether the editor accepts input while the field is {@link FieldModel#isEditable() editable}.
	 */
	static void follow(FieldModel model, Function<Object, String> source, boolean editable,
			TLScriptEditorReactControl editor) {
		ScriptFieldListener listener = new ScriptFieldListener(model, source, editable, editor);
		model.addListener(listener);
		editor.addCleanupAction(() -> model.removeListener(listener));
	}

	/**
	 * The text to show for the given field: the rejected one while it can be corrected, the source of
	 * the value otherwise.
	 */
	static String text(FieldModel model, Function<Object, String> source) {
		return model.isEditable() && model.getRejectedInput() instanceof String input ? input
			: source.apply(model.getValue());
	}

	@Override
	public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
		showText();
	}

	@Override
	public void onEditabilityChanged(FieldModel source, boolean editable) {
		_editor.setReadOnly(!(_editable && editable));
		if (_model.getRejectedInput() != null) {
			showText();
		}
	}

	@Override
	public void onValidationChanged(FieldModel source) {
		if (!Objects.equals(_shownInput, _model.getRejectedInput())) {
			showText();
		}
	}

	private void showText() {
		_shownInput = _model.getRejectedInput();
		_editor.setValue(text(_model, _source));
	}

}
