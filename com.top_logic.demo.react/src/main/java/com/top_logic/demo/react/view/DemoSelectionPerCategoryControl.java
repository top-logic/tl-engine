/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.react.view;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

import com.top_logic.basic.CollectionUtil;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.form.model.SimpleSelectFieldModel;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.LabelPosition;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.view.form.AttributeOptions;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.layout.view.form.RowSetBinding;
import com.top_logic.layout.view.form.RowSetEditSession;
import com.top_logic.layout.view.form.RowSetEditor;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;

/**
 * {@link ReactStackControl} showing the parts of a composition as one multi-select field per
 * category, see {@link DemoSelectionPerCategoryElement}.
 *
 * <p>
 * The fields stand side by side in a wrapping row. The parts are edited by a {@link RowSetEditor},
 * which this control is the presentation of. Each field is a select field of its own, whose value is the values of the part of its category.
 * An input in a field changes the parts in the edit session of the form; a change of the parts -
 * by the form's cancel, a save, or a script writing into the session - is shown in the fields.
 * While the form is edited, the fields are built again when the categories offered for the edited
 * object change.
 * </p>
 */
public class DemoSelectionPerCategoryControl extends ReactStackControl {

	private final ReactContext _context;

	private final RowSetEditor _editor;

	private final String _keyName;

	private final String _valuesName;

	private final DemoSelectionPerCategoryElement.Keys _keys;

	private final DemoSelectionPerCategoryElement.Options _options;

	/** The displayed fields, one per category, in display order. */
	private final List<CategoryField> _fields = new ArrayList<>();

	/** The categories the {@link #_fields} were built for. */
	private List<?> _builtKeys = List.of();

	/** Whether the {@link #_fields} were built for changing the parts. */
	private boolean _builtEditable;

	/**
	 * Whether the values of the {@link #_fields} are being set from the parts, so that the change
	 * is no input.
	 */
	private boolean _updating;

	/**
	 * Creates a {@link DemoSelectionPerCategoryControl}.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param formModel
	 *        The model of the form whose object holds the composition.
	 * @param binding
	 *        The composition whose parts are presented.
	 * @param keyName
	 *        The name of the attribute of a part holding its category.
	 * @param valuesName
	 *        The name of the multi-valued attribute of a part holding the chosen options.
	 * @param keys
	 *        The categories offered for an object, {@code null} for the options of the key
	 *        attribute.
	 * @param options
	 *        The options offered in a category, {@code null} for the options of the values
	 *        attribute.
	 */
	public DemoSelectionPerCategoryControl(ReactContext context, FormModel formModel, RowSetBinding binding,
			String keyName, String valuesName, DemoSelectionPerCategoryElement.Keys keys,
			DemoSelectionPerCategoryElement.Options options) {
		super(context, StackDirection.ROW, StackGap.LOOSE, StackAlign.START, true, List.of());
		_context = context;
		_editor = new RowSetEditor(this, new Presentation(), formModel, binding);
		_keyName = keyName;
		_valuesName = valuesName;
		_keys = keys;
		_options = options;
	}

	/**
	 * Builds the fields of the parts the form object has now.
	 *
	 * <p>
	 * Must be called after construction, see {@link RowSetEditor#init()}.
	 * </p>
	 */
	public void init() {
		_editor.init();
	}

	/**
	 * Builds the fields for the given parts, disposing the fields shown before.
	 */
	private void buildContent(List<? extends TLObject> rows, boolean editMode) {
		List<CategoryField> previous = new ArrayList<>(_fields);
		_fields.clear();
		buildFields(rows, editMode);
		for (CategoryField field : previous) {
			field.chrome().cleanupTree();
		}
	}

	private void buildFields(List<? extends TLObject> rows, boolean editMode) {
		TLObject owner = _editor.ownerObject();
		TLClass rowType = rowType(owner);
		if (rowType == null) {
			_builtKeys = List.of();
			setChildren(List.of());
			return;
		}
		TLStructuredTypePart keyPart = rowType.getPartOrFail(_keyName);
		TLStructuredTypePart valuesPart = rowType.getPartOrFail(_valuesName);

		_builtKeys = keys(owner, keyPart);
		_builtEditable = editMode;
		List<ReactControl> chromes = new ArrayList<>();
		for (Object key : _builtKeys) {
			CategoryField field = new CategoryField(key, keyPart, valuesPart,
				options(owner, key, valuesPart), valuesOf(rows, key, keyPart, valuesPart), editMode);
			_fields.add(field);
			chromes.add(field.chrome());
		}
		setChildren(chromes);
	}

	/**
	 * Shows the parts of the running edit session in the fields.
	 */
	private void refreshRows() {
		RowSetEditSession session = _editor.session();
		if (session == null) {
			return;
		}
		List<TLObject> rows = session.currentRows();
		for (CategoryField field : _fields) {
			field.show(valuesOf(rows, field.key(), field.keyPart(), field.valuesPart()));
		}
	}

	/**
	 * The type of the parts of the composition of the given object, {@code null} if the object
	 * holds no such composition.
	 */
	private TLClass rowType(TLObject owner) {
		TLStructuredTypePart composition = _editor.compositionPart();
		if (owner == null || composition == null) {
			return null;
		}
		if (owner.tType().getPart(composition.getName()) == null) {
			return null;
		}
		return _editor.binding().getRowType();
	}

	/**
	 * The categories offered for the given object.
	 */
	private List<?> keys(TLObject owner, TLStructuredTypePart keyPart) {
		if (_keys == null) {
			return nonNull(AttributeOptions.optionsFor(keyPart.getType()));
		}
		return nonNull(_keys.keys(owner));
	}

	/**
	 * The options offered in the given category.
	 */
	private List<?> options(TLObject owner, Object key, TLStructuredTypePart valuesPart) {
		if (_options == null) {
			return nonNull(AttributeOptions.optionsFor(valuesPart.getType()));
		}
		return nonNull(_options.options(owner, key));
	}

	private static List<?> nonNull(List<?> list) {
		return list == null ? List.of() : list;
	}

	/**
	 * The part of the given category among the given rows, {@code null} if there is none.
	 */
	private static TLObject rowOf(List<? extends TLObject> rows, Object key, TLStructuredTypePart keyPart) {
		for (TLObject row : rows) {
			if (Objects.equals(row.tValue(keyPart), key)) {
				return row;
			}
		}
		return null;
	}

	/**
	 * The options chosen in the given category: the values of its part among the given rows, empty
	 * if it has no part.
	 */
	private static List<Object> valuesOf(List<? extends TLObject> rows, Object key, TLStructuredTypePart keyPart,
			TLStructuredTypePart valuesPart) {
		TLObject row = rowOf(rows, key, keyPart);
		if (row == null) {
			return new ArrayList<>();
		}
		return new ArrayList<>(CollectionUtil.asList(row.tValue(valuesPart)));
	}

	/**
	 * Takes the options the user chose in the field of the given category into the parts.
	 *
	 * <p>
	 * A category without a part gets one, an emptied category loses its part, otherwise the values
	 * of the part are written.
	 * </p>
	 */
	private void takeInput(CategoryField field, Object newValue) {
		RowSetEditSession session = _editor.session();
		if (!_editor.isEditable()) {
			return;
		}
		List<?> chosen = CollectionUtil.asList(newValue);
		TLStructuredTypePart keyPart = field.keyPart();
		TLStructuredTypePart valuesPart = field.valuesPart();
		TLObject row = rowOf(session.currentRows(), field.key(), keyPart);
		if (chosen.isEmpty()) {
			if (row != null) {
				_editor.removeRow(row);
			}
		} else if (row == null) {
			Object stored = storedValue(valuesPart, chosen);
			TLObject created = _editor.addRow(part -> {
				part.tUpdate(keyPart, field.key());
				part.tUpdate(valuesPart, stored);
			});
			if (created == null) {
				// No part may be created: the field shows the parts as they are.
				refreshRows();
			}
		} else {
			TLObject buffer = session.editObject(row);
			if (buffer != null) {
				buffer.tUpdate(valuesPart, storedValue(valuesPart, chosen));
			}
		}
	}

	/**
	 * The given options in the collection the values attribute stores.
	 */
	private static Object storedValue(TLStructuredTypePart valuesPart, List<?> chosen) {
		return valuesPart.isOrdered() ? new ArrayList<>(chosen) : new LinkedHashSet<>(chosen);
	}

	/**
	 * Builds the fields again if the categories offered for the edited object changed.
	 *
	 * @return Whether the fields were built again.
	 */
	private boolean rebuildForKeys() {
		RowSetEditSession session = _editor.session();
		if (isDisposed() || session == null) {
			return false;
		}
		TLObject owner = _editor.ownerObject();
		TLClass rowType = rowType(owner);
		if (rowType == null) {
			return false;
		}
		List<?> keys = keys(owner, rowType.getPartOrFail(_keyName));
		if (keys.equals(_builtKeys)) {
			return false;
		}
		buildContent(session.currentRows(), _builtEditable);
		return true;
	}

	/**
	 * The fields as the presentation of the parts the {@link RowSetEditor} edits.
	 */
	private final class Presentation implements RowSetEditor.Presentation {

		@Override
		public void buildContent(List<? extends TLObject> rows, boolean editMode) {
			DemoSelectionPerCategoryControl.this.buildContent(rows, editMode);
		}

		@Override
		public void refreshRows() {
			DemoSelectionPerCategoryControl.this.refreshRows();
		}

		/**
		 * Builds the fields again when a value of the edited object changes the categories offered
		 * for it, shows the parts anew otherwise.
		 */
		@Override
		public void valueWritten(TLObject buffer, TLStructuredTypePart part) {
			if (buffer == _editor.ownerObject() && rebuildForKeys()) {
				return;
			}
			DemoSelectionPerCategoryControl.this.refreshRows();
		}

		@Override
		public void rowChanged(TLObject row, Collection<TLStructuredTypePart> parts) {
			DemoSelectionPerCategoryControl.this.refreshRows();
		}
	}

	/**
	 * The field of one category.
	 */
	private final class CategoryField implements FieldModelListener {

		private final Object _key;

		private final TLStructuredTypePart _keyPart;

		private final TLStructuredTypePart _valuesPart;

		private final SimpleSelectFieldModel _model;

		private final ReactFormFieldChromeControl _chrome;

		CategoryField(Object key, TLStructuredTypePart keyPart, TLStructuredTypePart valuesPart, List<?> options,
				List<Object> values, boolean editable) {
			_key = key;
			_keyPart = keyPart;
			_valuesPart = valuesPart;
			_model = new SimpleSelectFieldModel(values, options, true);
			_model.setEditable(editable);
			_model.addListener(this);

			String label = MetaLabelProvider.INSTANCE.getLabel(key);
			FieldSpec spec = FieldControlService.fieldSpec(valuesPart.getType(), valuesPart, label, true, _model);
			// The options are offered in the order they are computed in.
			spec.setOptionOrder(null);
			ReactControl input = FieldControlService.getInstance().createFieldControl(_context,
				valuesPart.getType(), valuesPart, spec, _model, null);
			_chrome = new ReactFormFieldChromeControl(_context, label, false, false, null, null, LabelPosition.TOP,
				false, true, input);
		}

		Object key() {
			return _key;
		}

		TLStructuredTypePart keyPart() {
			return _keyPart;
		}

		TLStructuredTypePart valuesPart() {
			return _valuesPart;
		}

		ReactFormFieldChromeControl chrome() {
			return _chrome;
		}

		/**
		 * Shows the given values in the field, without taking them as input.
		 */
		void show(List<Object> values) {
			if (sameValues(_model.getValue(), values)) {
				return;
			}
			_updating = true;
			try {
				_model.setValue(values);
			} finally {
				_updating = false;
			}
		}

		private boolean sameValues(Object current, List<Object> values) {
			return new HashSet<>(CollectionUtil.asList(current)).equals(new HashSet<>(values));
		}

		@Override
		public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
			if (_updating) {
				return;
			}
			takeInput(this, newValue);
		}

		@Override
		public void onEditabilityChanged(FieldModel source, boolean editable) {
			// The editability follows the session, see buildContent(List, boolean).
		}

		@Override
		public void onValidationChanged(FieldModel source) {
			// The field checks nothing of its own.
		}
	}

}
