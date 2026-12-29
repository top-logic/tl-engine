/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.react.control.form.ReactCheckboxControl;
import com.top_logic.layout.react.control.form.ReactFormBuilder;
import com.top_logic.layout.react.control.layout.LabelPosition;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.control.table.ColumnFilterUI;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.form.AttributeChanges;
import com.top_logic.layout.view.form.AttributeFieldModel;
import com.top_logic.layout.view.form.FallbackPlaceholder;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.DisplayAnnotations;
import com.top_logic.model.fallback.StorageWithFallback;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.impl.TransientModelFactory;
import com.top_logic.model.util.TLModelNamingConvention;
import com.top_logic.table.ColumnFilterState;
import com.top_logic.table.FilterState;
import com.top_logic.util.Resources;

/**
 * The {@link ColumnFilterUI} of a {@link ScriptedFilter}: a form over a transient instance of the
 * filter's parameter type, rendered with the same {@link FieldControlService} controls as any other
 * form. The transient instance lives across dialog openings (so the form remembers its values); each
 * {@link #read()} snapshots it (and the configured input channel values) into a
 * {@link ScriptedFilterState}.
 *
 * <p>
 * Below the parameters, the form offers to invert the filter, as the dialog of every other kind of
 * filter does: an inverted filter selects exactly the rows the filter does not.
 * </p>
 */
public class ScriptedFilterUI implements ColumnFilterUI {

	private final ScriptedFilter _filter;

	private final List<ViewChannel> _inputChannels;

	private final TLObject _instance;

	private final AbstractFieldModel _invert = new AbstractFieldModel(Boolean.FALSE);

	/**
	 * Creates a {@link ScriptedFilterUI}.
	 *
	 * @param filter
	 *        The filter providing the parameter type.
	 * @param inputChannels
	 *        The resolved extra input channels, snapshotted on {@link #read()}.
	 */
	public ScriptedFilterUI(ScriptedFilter filter, List<ViewChannel> inputChannels) {
		_filter = filter;
		_inputChannels = inputChannels;
		_instance = TransientModelFactory.createTransientObject((TLClass) filter.filterType());
	}

	@Override
	public ReactControl buildForm(ReactContext context) {
		ReactFormBuilder form = new ReactFormBuilder(context);
		FieldControlService controls = FieldControlService.getInstance();
		Resources resources = Resources.getInstance();
		ParameterChanges changes = new ParameterChanges();
		for (TLStructuredTypePart part : _filter.filterType().getAllParts()) {
			if (DisplayAnnotations.isHidden(part)) {
				continue;
			}
			// A reference is chosen from options like in every other form.
			AttributeFieldModel model = controls.createModel(_instance, part, null);
			model.followEdit(changes);
			changes.announce(model);
			ReactControl input = controls.createFieldControl(context, part, model);
			ReactFormFieldChromeControl field =
				form.addField(resources.getString(TLModelNamingConvention.getTypePartLabelKey(part)), input);
			FallbackPlaceholder.display(model, input, field);
		}
		form.addField(resources.getString(com.top_logic.table.filter.I18NConstants.FILTER_INVERT),
			new ReactCheckboxControl(context, _invert)).setLabelPosition(LabelPosition.AFTER);
		return form.build();
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The {@link ScriptedFilter#label() label} of the filter, where it states one.
	 * </p>
	 */
	@Override
	public ResKey title() {
		return _filter.label();
	}

	@Override
	public FilterState read() {
		Object[] inputs = new Object[_inputChannels.size()];
		for (int n = 0; n < _inputChannels.size(); n++) {
			inputs[n] = _inputChannels.get(n).get();
		}
		ScriptedFilterState state = new ScriptedFilterState(snapshot(), inputs);
		return Boolean.TRUE.equals(_invert.getValue()) ? ColumnFilterState.invert(state) : state;
	}

	/**
	 * A transient copy of the current parameter values, so a later edit (or cancel) of the form does
	 * not retroactively change an already-applied filter.
	 */
	private TLObject snapshot() {
		TLObject copy = TransientModelFactory.createTransientObject((TLClass) _filter.filterType());
		for (TLStructuredTypePart part : _filter.filterType().getAllParts()) {
			if (!part.isDerived()) {
				copy.tUpdate(part, StorageWithFallback.getStoredValue(_instance, part));
			}
		}
		return copy;
	}

	/**
	 * The edit of the parameters: the changes of the fields of one form.
	 */
	private static final class ParameterChanges implements AttributeChanges {

		private final List<FormControl.FieldChangeListener> _listeners = new ArrayList<>();

		/** The parameters are written to the transient instance directly. */
		@Override
		public OverlayLookup overlays() {
			return null;
		}

		@Override
		public Runnable observe(FormControl.FieldChangeListener listener) {
			_listeners.add(listener);
			return () -> _listeners.remove(listener);
		}

		/** Announces the changes of the given field. */
		void announce(AttributeFieldModel model) {
			model.addListener(new FieldModelListener() {
				@Override
				public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
					for (FormControl.FieldChangeListener listener : new ArrayList<>(_listeners)) {
						listener.onFieldChanged(model.getObject(), model.getPart());
					}
				}

				@Override
				public void onEditabilityChanged(FieldModel source, boolean editable) {
					// Not a value change.
				}

				@Override
				public void onValidationChanged(FieldModel source) {
					// Not a value change.
				}
			});
		}
	}

}
