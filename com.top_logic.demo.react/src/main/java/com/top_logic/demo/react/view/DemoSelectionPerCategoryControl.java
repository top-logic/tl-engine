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
import com.top_logic.layout.react.control.TeardownScope;
import com.top_logic.layout.react.control.layout.LabelPosition;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.common.ReactAlertControl;
import com.top_logic.layout.react.control.overlay.ReactSnackbarControl.Variant;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.view.form.AttributeFieldModel;
import com.top_logic.layout.view.form.AttributeOptions;
import com.top_logic.layout.view.form.BoundFieldModel;
import com.top_logic.layout.view.form.CompositionFieldModel;
import com.top_logic.layout.view.form.FallbackPlaceholder;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.layout.view.form.RowSetBinding;
import com.top_logic.layout.view.form.RowSetEditSession;
import com.top_logic.layout.view.form.RowSetEditor;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.util.Resources;

/**
 * {@link ReactStackControl} showing the parts of a composition as one multi-select field per
 * category, see {@link DemoSelectionPerCategoryElement}.
 *
 * <p>
 * The fields stand side by side in a wrapping row. The parts are edited by a {@link RowSetEditor},
 * which this control is the presentation of. While the form is edited, the field of a category
 * with a part edits the values of that part through the field model of the editor (see
 * {@link RowSetEditor#attributeModel(TLObject, TLStructuredTypePart)}), so that it shows the errors
 * of the constraints of the values attribute and its mandatory state; taking back the last option
 * removes the part. The field of a category without a part is a select field of its own: choosing
 * the first option creates the part, and the field switches to the field model of the new part. A
 * change of the parts - by the form's cancel, a save, or a script writing into the session - is
 * shown in the fields. While the form is edited, the fields are built again when the categories
 * offered for the edited object change.
 * </p>
 *
 * <p>
 * An error of the composition itself - a constraint of the composition attribute - is shown in a
 * line below the fields.
 * </p>
 */
public class DemoSelectionPerCategoryControl extends ReactStackControl {

	private final ReactContext _context;

	private final RowSetEditor _editor;

	private final String _keyName;

	private final String _valuesName;

	private final DemoSelectionPerCategoryElement.Keys _keys;

	private final DemoSelectionPerCategoryElement.Options _options;

	/** The row of the fields of the categories. */
	private final ReactStackControl _fieldRow;

	/** The line showing the error of the composition, hidden while it has none. */
	private final ReactAlertControl _error;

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
		super(context, StackDirection.COLUMN, StackGap.DEFAULT, StackAlign.STRETCH, false, List.of());
		_context = context;
		_fieldRow = new ReactStackControl(context, StackDirection.ROW, StackGap.LOOSE, StackAlign.START, true,
			List.of());
		_error = new ReactAlertControl(context);
		_error.setVariant(Variant.ERROR);
		setChildren(List.of(_fieldRow, _error));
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
		TeardownScope.run(() -> {
			for (CategoryField field : previous) {
				field.chrome().cleanupTree();
			}
		});
	}

	private void buildFields(List<? extends TLObject> rows, boolean editMode) {
		TLObject owner = _editor.ownerObject();
		TLClass rowType = rowType(owner);
		if (rowType == null) {
			_builtKeys = List.of();
			_fieldRow.setChildren(List.of());
			return;
		}
		TLStructuredTypePart keyPart = rowType.getPartOrFail(_keyName);
		TLStructuredTypePart valuesPart = rowType.getPartOrFail(_valuesName);

		_builtKeys = keys(owner, keyPart);
		_builtEditable = editMode;
		List<ReactControl> chromes = new ArrayList<>();
		for (Object key : _builtKeys) {
			CategoryField field = new CategoryField(key, keyPart, valuesPart, options(owner, key, valuesPart));
			field.bind(rows);
			_fields.add(field);
			chromes.add(field.chrome());
		}
		_fieldRow.setChildren(chromes);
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
			field.bind(rows);
		}
	}

	/**
	 * Shows the error of the composition below the fields, hides the line while there is none.
	 */
	private void updateErrorDisplay() {
		CompositionFieldModel compositionModel = _editor.fieldModel();
		if (compositionModel != null && compositionModel.hasError()) {
			_error.setMessage(Resources.getInstance().getString(compositionModel.getError()));
			_error.show();
		} else {
			_error.hide();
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
	 * Creates the part of the given category with the options the user chose in its field, which
	 * has no part yet.
	 */
	private void createPart(CategoryField field, List<?> chosen) {
		if (!_editor.isEditable() || chosen.isEmpty()) {
			return;
		}
		TLStructuredTypePart keyPart = field.keyPart();
		TLStructuredTypePart valuesPart = field.valuesPart();
		Object stored = storedValue(valuesPart, chosen);
		TLObject created = _editor.addRow(part -> {
			part.tUpdate(keyPart, field.key());
			part.tUpdate(valuesPart, stored);
		});
		if (created == null) {
			// No part may be created: the field shows the parts as they are.
			refreshRows();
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

		@Override
		public void updateErrorDisplay() {
			DemoSelectionPerCategoryControl.this.updateErrorDisplay();
		}
	}

	/**
	 * The field of one category.
	 *
	 * <p>
	 * While the form is edited and the category has a part, the field edits the values of the part
	 * through the field model the {@link RowSetEditor} offers for them. Otherwise it is a select
	 * field of its own, showing the values of the part and, while the form is edited, creating the
	 * part with the first option chosen.
	 * </p>
	 */
	private final class CategoryField implements FieldModelListener {

		private final Object _key;

		private final TLStructuredTypePart _keyPart;

		private final TLStructuredTypePart _valuesPart;

		private final List<?> _options;

		private final String _label;

		private final ReactFormFieldChromeControl _chrome;

		/** The part whose values the field edits, {@code null} for a field of its own. */
		private TLObject _row;

		/** The model of the field shown, {@code null} before the field is {@link #bind(List) bound}. */
		private FieldModel _model;

		/** Whether {@link #_model} is a select field of its own. */
		private boolean _ownModel;

		CategoryField(Object key, TLStructuredTypePart keyPart, TLStructuredTypePart valuesPart, List<?> options) {
			_key = key;
			_keyPart = keyPart;
			_valuesPart = valuesPart;
			_options = options;
			_label = MetaLabelProvider.INSTANCE.getLabel(key);
			_chrome = new ReactFormFieldChromeControl(_context, _label, false, false, null, null, LabelPosition.TOP,
				false, true, null);
			_chrome.addCleanupAction(this::unbind);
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
		 * Shows the part of the category among the given rows: edited through the field model of
		 * the editor while the form is edited, as values of a field of its own otherwise.
		 */
		void bind(List<? extends TLObject> rows) {
			TLObject row = rowOf(rows, _key, _keyPart);
			BoundFieldModel partModel = row == null ? null : _editor.attributeModel(row, _valuesPart);
			if (partModel != null) {
				if (partModel != _model) {
					showModel(row, partModel, false);
				}
				return;
			}
			List<Object> values = valuesOf(rows, _key, _keyPart, _valuesPart);
			boolean editable = row == null && _builtEditable;
			if (!_ownModel || _row != row || _model.isEditable() != editable) {
				SimpleSelectFieldModel ownModel = new SimpleSelectFieldModel(values, _options, true);
				ownModel.setEditable(editable);
				showModel(row, ownModel, true);
			} else {
				show(values);
			}
		}

		/**
		 * Shows the given model in the field, replacing the one shown before.
		 */
		private void showModel(TLObject row, FieldModel model, boolean ownModel) {
			unbind();
			_row = row;
			_model = model;
			_ownModel = ownModel;
			model.addListener(this);

			FieldSpec spec = FieldControlService.fieldSpec(_valuesPart.getType(), _valuesPart, _label, true, model);
			// The options are offered in the order they are computed in.
			spec.setOptionOrder(null);
			ReactControl input = FieldControlService.getInstance().createFieldControl(_context,
				_valuesPart.getType(), _valuesPart, spec, model, null);
			_chrome.setField(input);
			// The chrome shows the error of the model below the input.
			_chrome.setFieldModel(model);
			_chrome.setRequired(model.isMandatory());
			if (model instanceof AttributeFieldModel attributeModel) {
				FallbackPlaceholder.display(attributeModel, input, _chrome);
			}
		}

		/**
		 * Stops following the model shown.
		 */
		private void unbind() {
			if (_model != null) {
				_model.removeListener(this);
			}
		}

		/**
		 * Shows the given values in a field of its own, without taking them as input.
		 */
		private void show(List<Object> values) {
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

		/**
		 * Creates the part of a field of its own with the first option chosen, removes the part
		 * whose last option was taken back. Any other input reaches the part through its field
		 * model.
		 */
		@Override
		public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
			if (_updating || source != _model) {
				return;
			}
			List<?> chosen = CollectionUtil.asList(newValue);
			if (_ownModel) {
				if (_row == null) {
					createPart(this, chosen);
				}
			} else if (chosen.isEmpty()) {
				_editor.removeRow(_row);
			}
		}

		@Override
		public void onEditabilityChanged(FieldModel source, boolean editable) {
			// The editability follows the session, see bind(List).
		}

		@Override
		public void onValidationChanged(FieldModel source) {
			// The error is shown by the chrome, which follows the model itself.
			_chrome.setRequired(source.isMandatory());
		}
	}

}
