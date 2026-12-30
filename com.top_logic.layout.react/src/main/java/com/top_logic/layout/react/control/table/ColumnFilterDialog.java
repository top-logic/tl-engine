/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.table;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.form.model.SelectFieldModel;
import com.top_logic.layout.form.model.SimpleSelectFieldModel;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.TeardownScope;
import com.top_logic.layout.react.control.common.ReactAlertControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.form.MappedFieldModel;
import com.top_logic.layout.react.control.form.ReactCheckboxControl;
import com.top_logic.layout.react.control.form.ReactFormBuilder;
import com.top_logic.layout.react.control.form.ReactSelectFormFieldControl;
import com.top_logic.layout.react.control.form.ReactTextInputControl;
import com.top_logic.layout.react.control.layout.LabelPosition;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.layout.ReactStackControl.StackAlign;
import com.top_logic.layout.react.control.layout.ReactStackControl.StackDirection;
import com.top_logic.layout.react.control.layout.ReactStackControl.StackGap;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.control.select.SelectDisplay;
import com.top_logic.table.ColumnFilter;
import com.top_logic.table.FilterState;
import com.top_logic.table.Option;
import com.top_logic.table.filter.BoundCodec;
import com.top_logic.table.filter.ColumnFilterEditor;
import com.top_logic.table.filter.FilterField;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * The body of the filter dialog of a column, composed of standard React controls around a
 * {@link ColumnFilterEditor}.
 *
 * <p>
 * A column offering several kinds of filter gets a segmented switch of the kinds above the form of
 * the active kind; switching replaces the form, while each kind keeps what was entered in it. A
 * kind the column does not {@link ColumnFilterEditor#offered(String) offer} for its current values
 * appears in the switch only while it is the active one - because the state of the column is of
 * that kind -, marked as not available, and its form is introduced by a notice saying so.
 * </p>
 *
 * <p>
 * The fields of the active kind are laid out as a form. A field holding a value of the column (a
 * bound of a range) is entered with the input the {@link FilterFieldFactory} creates for the
 * column - a date picker, a number field -, as text otherwise. A field selecting an option is a
 * row of a checkbox, the value shown as the factory shows a cell of the column, and the number of
 * rows matching it; the checkbox is named by the label of the option. A field
 * {@link FilterField#source() following} another one changes its label and is shown or hidden as
 * the value of that field changes, e.g. the bounds of a range as the comparison operator changes.
 * </p>
 *
 * <p>
 * A field {@link FilterField#isRebuilding() rebuilding} the fields of the editor - the search text of
 * a long list of values - stays in place while its value changes; the fields following it are
 * fetched from the editor again and replace the ones shown, so that the input keeps its focus. A
 * {@link FilterField#isNotice() notice} is shown as a message.
 * </p>
 */
public class ColumnFilterDialog {

	private final ReactContext _context;

	private final String _column;

	private final ColumnFilterEditor _editor;

	private final FilterFieldFactory _factory;

	private final Resources _resources;

	private final ReactStackControl _content;

	private final ReactControl _body;

	/**
	 * Creates a {@link ColumnFilterDialog}.
	 *
	 * @param context
	 *        The context the controls are created in.
	 * @param column
	 *        The name of the filtered column.
	 * @param editor
	 *        The editor of the filter of the column.
	 * @param factory
	 *        Creates the controls depending on the type of the values of the column.
	 */
	public ColumnFilterDialog(ReactContext context, String column, ColumnFilterEditor editor,
			FilterFieldFactory factory) {
		_context = context;
		_column = column;
		_editor = editor;
		_factory = factory;
		_resources = Resources.getInstance();
		_content = column(content());
		List<String> kinds = switchableKinds();
		if (kinds.size() > 1) {
			_body = column(List.of(kindSwitch(kinds), _content));
		} else {
			_body = _content;
		}
	}

	/**
	 * The control showing the dialog body.
	 */
	public ReactControl body() {
		return _body;
	}

	/**
	 * The filter state the user entered, see {@link ColumnFilterEditor#read()}.
	 *
	 * @throws TopLogicException
	 *         If a displayed field shows an input it has {@link FieldModel#getInputError() rejected}:
	 *         the editor does not hold what the user sees.
	 */
	public FilterState read() {
		for (FilterField field : _editor.fields()) {
			if (field.isNotice() || !field.isVisible()) {
				continue;
			}
			ResKey error = field.model().getInputError();
			if (error != null) {
				throw new TopLogicException(error);
			}
		}
		return _editor.read();
	}

	/**
	 * The editor this dialog edits.
	 */
	public ColumnFilterEditor editor() {
		return _editor;
	}

	/**
	 * The kinds the switch offers: the offered ones, and the active one, also when it is not offered.
	 */
	private List<String> switchableKinds() {
		List<String> result = new ArrayList<>();
		for (ColumnFilter<?> filter : _editor.kinds()) {
			String kind = filter.kind();
			if (_editor.offered(kind) || kind.equals(_editor.activeKind())) {
				result.add(kind);
			}
		}
		return result;
	}

	/**
	 * The segmented choice of the kind of filter.
	 *
	 * <p>
	 * The value of the model of a {@link ReactDropdownSelectControl} is the list of the selected
	 * options, a single one in a choice that is not {@link SelectFieldModel#isMultiple() multiple}.
	 * </p>
	 */
	private ReactControl kindSwitch(List<String> kinds) {
		SimpleSelectFieldModel model = new SimpleSelectFieldModel(List.of(_editor.activeKind()), kinds, false);
		model.setNullable(false);
		model.addListener(new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
				if (newValue instanceof List<?> selection && selection.size() == 1) {
					String kind = String.valueOf(selection.get(0));
					if (!kind.equals(_editor.activeKind())) {
						switchTo(kind);
					}
				}
			}

			@Override
			public void onEditabilityChanged(FieldModel source, boolean editable) {
				// The choice stays editable.
			}

			@Override
			public void onValidationChanged(FieldModel source) {
				// A choice among the offered kinds is always valid.
			}
		});
		LabelProvider labels = value -> kindLabel(String.valueOf(value));
		ReactDropdownSelectControl select =
			new ReactDropdownSelectControl(_context, model, labels, null, false, SelectDisplay.SEGMENTED);
		ReactFormBuilder form = new ReactFormBuilder(_context);
		form.addField(_resources.getString(I18NConstants.FILTER_KIND), select);
		return form.build();
	}

	private String kindLabel(String kind) {
		for (ColumnFilter<?> filter : _editor.kinds()) {
			if (filter.kind().equals(kind)) {
				String label = _resources.getString(filter.kindLabel());
				return _editor.offered(kind) ? label
					: _resources.getString(I18NConstants.FILTER_KIND_NOT_AVAILABLE__KIND.fill(label));
			}
		}
		return kind;
	}

	/**
	 * Makes the given kind of filter the active one, showing its form.
	 */
	void switchTo(String kind) {
		_editor.setActiveKind(kind);
		List<ReactControl> previous = new ArrayList<>(_content.displayedChildren());
		_content.setChildren(content());
		// The previous form is no longer displayed; the editors behind it keep what was entered.
		TeardownScope.run(() -> previous.forEach(ReactControl::cleanupTree));
	}

	/**
	 * The controls showing the active kind of filter: a notice if it is not offered, then its
	 * fields.
	 */
	private List<ReactControl> content() {
		List<ReactControl> result = new ArrayList<>();
		if (!_editor.offered(_editor.activeKind())) {
			result.add(notice(_resources.getString(I18NConstants.FILTER_KIND_NOT_AVAILABLE_NOTICE)));
		}
		result.addAll(controls(_editor.fields()));
		return result;
	}

	/**
	 * The controls showing the given fields. The fields following a
	 * {@link FilterField#isRebuilding() rebuilding} field are shown in a part of their own that is
	 * rebuilt when the value of that field changes.
	 */
	private List<ReactControl> controls(List<FilterField> fields) {
		for (int n = 0; n < fields.size(); n++) {
			FilterField field = fields.get(n);
			if (field.isRebuilding()) {
				List<ReactControl> result = layout(fields.subList(0, n + 1));
				result.add(rebuilt(field.model(), fields.subList(n + 1, fields.size())));
				return result;
			}
		}
		return layout(fields);
	}

	/**
	 * The part showing the given fields following the given model of a
	 * {@link FilterField#isRebuilding() rebuilding} field, rebuilt from the fields of the editor
	 * following that model whenever its value changes.
	 */
	private ReactControl rebuilt(FieldModel source, List<FilterField> following) {
		ReactStackControl part = column(controls(following));
		FieldModelListener listener = new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel model, Object oldValue, Object newValue) {
				List<ReactControl> previous = new ArrayList<>(part.displayedChildren());
				part.setChildren(controls(following(source)));
				TeardownScope.run(() -> previous.forEach(ReactControl::cleanupTree));
			}

			@Override
			public void onEditabilityChanged(FieldModel model, boolean editable) {
				// Only the value of the source shapes the fields.
			}

			@Override
			public void onValidationChanged(FieldModel model) {
				// Only the value of the source shapes the fields.
			}
		};
		source.addListener(listener);
		part.addCleanupAction(() -> source.removeListener(listener));
		return part;
	}

	/**
	 * The current fields of the editor following the field with the given model.
	 */
	private List<FilterField> following(FieldModel source) {
		List<FilterField> fields = _editor.fields();
		for (int n = 0; n < fields.size(); n++) {
			if (fields.get(n).model() == source) {
				return fields.subList(n + 1, fields.size());
			}
		}
		return List.of();
	}

	/**
	 * The controls showing the given fields: the option rows in a column of their own, the other
	 * fields as a form, a notice as a message.
	 */
	private List<ReactControl> layout(List<FilterField> fields) {
		List<ReactControl> result = new ArrayList<>();
		ReactFormBuilder form = null;
		List<ReactControl> options = null;
		for (FilterField field : fields) {
			if (field.isNotice()) {
				if (form != null) {
					result.add(form.build());
					form = null;
				}
				if (options != null) {
					result.add(column(options));
					options = null;
				}
				result.add(notice(label(field.label())));
			} else if (field.option() != null) {
				if (form != null) {
					result.add(form.build());
					form = null;
				}
				if (options == null) {
					options = new ArrayList<>();
				}
				options.add(optionRow(field));
			} else {
				if (options != null) {
					result.add(column(options));
					options = null;
				}
				if (form == null) {
					form = new ReactFormBuilder(_context);
				}
				addField(form, field);
			}
		}
		if (options != null) {
			result.add(column(options));
		}
		if (form != null) {
			result.add(form.build());
		}
		return result;
	}

	/**
	 * A message shown in the dialog; a {@link ReactAlertControl} starts out hidden.
	 */
	private ReactAlertControl notice(String message) {
		ReactAlertControl notice = new ReactAlertControl(_context);
		notice.setMessage(message);
		notice.show();
		return notice;
	}

	private void addField(ReactFormBuilder form, FilterField field) {
		ReactControl input = fieldControl(field);
		ReactFormFieldChromeControl chrome = form.addField(label(field.label()), input);
		ReactTextControl boxLabel;
		if (input instanceof ReactCheckboxControl box) {
			// A checkbox reads as its own statement ("Yes", "case sensitive"), so the label belongs
			// next to the box, drawn as the label of an option is.
			boxLabel = new ReactTextControl(_context, label(field.label()));
			labelBox(chrome, box, boxLabel);
		} else {
			boxLabel = null;
		}
		chrome.setVisible(field.isVisible());
		FieldModel source = field.source();
		if (source != null) {
			follow(chrome, boxLabel, field, source);
		}
	}

	/**
	 * Displays the given control beside the given box as its label. The field around the box shows no
	 * label of its own.
	 */
	private static void labelBox(ReactFormFieldChromeControl chrome, ReactCheckboxControl box, ReactControl label) {
		box.setLabelContent(label);
		chrome.setLabelPosition(LabelPosition.HIDDEN);
	}

	/**
	 * Updates the label and the visibility of the given field whenever the value of the field it
	 * {@link FilterField#source() follows} changes.
	 *
	 * @param boxLabel
	 *        The label beside the box of the field, {@code null} for a field that is no box.
	 */
	private void follow(ReactFormFieldChromeControl chrome, ReactTextControl boxLabel, FilterField field, FieldModel source) {
		FieldModelListener listener = new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel model, Object oldValue, Object newValue) {
				String label = label(field.label());
				chrome.setLabel(label);
				if (boxLabel != null) {
					boxLabel.setText(label);
				}
				chrome.setVisible(field.isVisible());
			}

			@Override
			public void onEditabilityChanged(FieldModel model, boolean editable) {
				// Only the value of the source shapes the field.
			}

			@Override
			public void onValidationChanged(FieldModel model) {
				// Only the value of the source shapes the field.
			}
		};
		source.addListener(listener);
		chrome.addCleanupAction(() -> source.removeListener(listener));
	}

	/**
	 * A row selecting an option: the checkbox, named by the label of the option, the value shown as
	 * a cell of the column shows it - or the label of an option that
	 * {@link FilterField#isColumnValue() is no value of the column} -, and the number of rows
	 * matching it.
	 *
	 * <p>
	 * The value is the {@link ReactCheckboxControl#setLabelContent(ReactControl) label} of the checkbox, so
	 * that a click on it ticks the option. It is displayed {@link ReactContext#withoutObjectLinks()
	 * without object links}, which would lead away from the dialog instead.
	 * </p>
	 */
	private ReactControl optionRow(FilterField field) {
		Option option = field.option();
		ReactControl display = field.isColumnValue()
			? _factory.valueDisplay(_context.withoutObjectLinks(), _column, option.value())
			: null;
		if (display == null) {
			display = new ReactTextControl(_context, label(option.label()));
		}
		ReactCheckboxControl box = new ReactCheckboxControl(_context, field.model());
		ReactFormFieldChromeControl check =
			new ReactFormFieldChromeControl(_context, label(field.label()), box);
		labelBox(check, box, display);
		List<ReactControl> parts = new ArrayList<>(List.of(check));
		if (field.count() != null) {
			parts.add(new ReactTextControl(_context, "(" + field.count() + ")"));
		}
		return new ReactStackControl(_context, StackDirection.ROW, StackGap.COMPACT, StackAlign.BASELINE, false,
			parts);
	}

	/**
	 * The input of a field: the value input of the factory for a value of the column, a dropdown for
	 * a choice, a checkbox for a flag, a text input otherwise.
	 */
	private ReactControl fieldControl(FilterField field) {
		FieldModel model = field.model();
		if (field.valueCodec() != null) {
			ReactControl input = _factory.valueInput(_context, _column, model);
			if (input != null) {
				return input;
			}
			return new ReactTextInputControl(_context, textModel(model, field.valueCodec()));
		}
		if (model instanceof SelectFieldModel selectModel) {
			LabelProvider labels = field.optionLabels() != null ? field.optionLabels() : String::valueOf;
			return new ReactSelectFormFieldControl(_context, selectModel, labels);
		}
		if (model.getValue() instanceof Boolean) {
			return new ReactCheckboxControl(_context, model);
		}
		return new ReactTextInputControl(_context, model);
	}

	/**
	 * A text field model editing the typed value of the given model as the text the given codec
	 * writes and reads; a text the codec cannot read is {@link FieldModel#rejectInput rejected}.
	 */
	private static <V> FieldModel textModel(FieldModel typed, BoundCodec<V> codec) {
		return new MappedFieldModel(typed, value -> text(codec, value), text -> value(codec, text)) {
			@Override
			public void setValue(Object newValue) {
				String text = StringServices.nonNull((String) newValue);
				if (!text.isBlank() && value(codec, text) == null) {
					rejectInput(I18NConstants.ERROR_INVALID_FILTER_VALUE__VALUE.fill(text), text);
					return;
				}
				discardRejectedInput();
				super.setValue(text);
			}
		};
	}

	@SuppressWarnings("unchecked")
	private static <V> String text(BoundCodec<V> codec, Object value) {
		return StringServices.nonNull(codec.format((V) value));
	}

	private static <V> V value(BoundCodec<V> codec, Object text) {
		return codec.parse((String) text);
	}

	private ReactStackControl column(List<? extends ReactControl> children) {
		return new ReactStackControl(_context, StackDirection.COLUMN, StackGap.DEFAULT, StackAlign.STRETCH, false,
			children);
	}

	private String label(ResKey key) {
		return key == null ? "" : _resources.getString(key);
	}

}
