/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.InheritedValueDisplay;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.view.model.ReadValues;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.fallback.StorageWithFallback;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.form.TracingScope;
import com.top_logic.model.listen.ModelScope;

/**
 * Displays the fallback value of an attribute with a {@link StorageWithFallback} as placeholder of
 * its form field.
 *
 * <p>
 * An editable field of such an attribute holds only the explicit value of the attribute (see
 * {@link #fieldValue(TLObject, TLStructuredTypePart, boolean)}): an empty field stores no value,
 * the fallback applies. While the field is empty, the input shows the fallback value as inherited
 * value, see {@link InheritedValueDisplay#setFallbackValue(Object)}: by default as its
 * {@link ReactFormFieldControl#setPlaceholder(String) placeholder}, written the way the input
 * writes its values ({@link ReactFormFieldControl#formatValue(Object)}).
 * </p>
 *
 * <p>
 * While an editable field holds an explicit value, its container offers to
 * {@link ReactFormFieldChromeControl#setResetAction(Runnable) reset} it, which removes the explicit
 * value. This also serves an input that has no empty state of its own to return to.
 * </p>
 *
 * <p>
 * The fallback value is computed over the overlays of the edit the field takes part in - the one of
 * its form, or of the rows of a table - in a {@link TracingScope}, which records the attributes the
 * computation reads. When one of those attributes changes in the edit, the placeholder is computed
 * again. This includes a fallback attribute that is itself derived from other attributes.
 * </p>
 *
 * <p>
 * While the field is displayed, the placeholder is also computed again when a commit changes one of
 * the values the computation has read, of whatever object.
 * </p>
 *
 * <p>
 * A field that is not editable displays the value of the attribute as it is, the explicit value or
 * the fallback, and shows no placeholder.
 * </p>
 *
 * <p>
 * The field container is marked with the {@link StorageWithFallback#getCssFallback() fallback CSS
 * class} while the attribute has no explicit value and with the
 * {@link StorageWithFallback#getCssExplicit() explicit CSS class} otherwise, see
 * {@link ReactFormFieldChromeControl#setStateCssClass(String)}.
 * </p>
 *
 * <p>
 * An attribute that {@link StorageWithFallback#canInherit(TLStructuredType) cannot inherit} a value
 * always counts as having an explicit value. Its field shows no inherited value and offers no reset.
 * </p>
 *
 * <p>
 * A field of an attribute without a {@link StorageWithFallback} is left as it is.
 * </p>
 */
public class FallbackPlaceholder {

	private final AttributeChanges _edit;

	private final AttributeFieldModel _model;

	private final ReactControl _input;

	private final ReactFormFieldChromeControl _chrome;

	private final ObservedComputation<Fallback> _fallback;

	/** Stops following the changes of the {@link #_edit}. */
	private final Runnable _unfollowEdit;

	private final FieldModelListener _modelListener = new FieldModelListener() {
		@Override
		public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
			update();
		}

		@Override
		public void onEditabilityChanged(FieldModel source, boolean editable) {
			update();
		}

		@Override
		public void onValidationChanged(FieldModel source) {
			// The validation of the value has no say in its fallback.
		}
	};

	/**
	 * The attributes the last computation of the fallback value read.
	 */
	private ReadAttributes _dependencies = new ReadAttributes();

	/**
	 * Whether this instance has set the inherited value, the CSS class and the reset action of the
	 * field, which it has to remove when the field no longer displays an attribute with a fallback.
	 */
	private boolean _applied;

	private boolean _disposed;

	/**
	 * Creates a {@link FallbackPlaceholder} and displays the current fallback value.
	 *
	 * @param model
	 *        The model of the field. The edit it {@link AttributeFieldModel#followEdit(AttributeChanges)
	 *        follows} provides the overlays the fallback is computed over and the notifications
	 *        about changed values.
	 * @param input
	 *        The input control displaying the model, receiving the placeholder.
	 * @param chrome
	 *        The container of the field, receiving the CSS class.
	 * @param modelScope
	 *        The scope reporting the stored changes, may deliver {@code null}.
	 * @param displayable
	 *        Whether the user may still see the attribute. Asked before a fallback changed by a
	 *        commit is displayed.
	 */
	FallbackPlaceholder(AttributeFieldModel model, ReactControl input, ReactFormFieldChromeControl chrome,
			Supplier<ModelScope> modelScope, BooleanSupplier displayable) {
		_edit = model.getEdit();
		_model = model;
		_input = input;
		_chrome = chrome;
		// Only an editable field shows the fallback apart from its value.
		_fallback = new ObservedComputation<>(chrome, modelScope,
			() -> _model.isEditable() && storage(_model.getPart()) != null, this::compute, displayable, this::show);
		_model.addListener(_modelListener);
		_unfollowEdit = _edit == null ? null : _edit.observe(this::onFieldChanged);
		update();
	}

	/**
	 * Displays the fallback value of the attribute of the given model in an input that is not the one
	 * of an {@link AttributeFieldControl}, e.g. the one of a table cell, for as long as the input
	 * exists. Does nothing for an attribute without a {@link StorageWithFallback}.
	 *
	 * @param model
	 *        The model of the field, bound to the same attribute as long as the input exists. It
	 *        {@link AttributeFieldModel#followEdit(AttributeChanges) follows} the edit it takes part
	 *        in already.
	 * @param input
	 *        The input control displaying the model.
	 * @param chrome
	 *        The container of the input.
	 */
	public static void display(AttributeFieldModel model, ReactControl input, ReactFormFieldChromeControl chrome) {
		if (storage(model.getPart()) == null) {
			return;
		}
		FallbackPlaceholder placeholder = new FallbackPlaceholder(model, input, chrome,
			() -> chrome.getReactContext().getModelScope(), model::isReadable);
		input.addCleanupAction(placeholder::dispose);
	}

	/**
	 * The {@link StorageWithFallback} of the given attribute, {@code null} if it has none.
	 */
	public static StorageWithFallback storage(TLStructuredTypePart part) {
		return part.getStorageImplementation() instanceof StorageWithFallback fallback ? fallback : null;
	}

	/**
	 * Whether an attribute holds the explicit value of an attribute with a
	 * {@link StorageWithFallback}, see
	 * {@link StorageWithFallback#getStorageAttributes(TLStructuredType, TLStructuredTypePart)}.
	 *
	 * @param type
	 *        The type of the object having the attributes.
	 * @param candidate
	 *        The attribute that may be the storage attribute.
	 * @param part
	 *        The attribute that may have a fallback.
	 */
	static boolean isStorageAttribute(TLStructuredType type, TLStructuredTypePart candidate,
			TLStructuredTypePart part) {
		TLStructuredTypePart definition = candidate.getDefinition();
		return StorageWithFallback.getStorageAttributes(type, part).stream()
			.anyMatch(storageAttr -> storageAttr.getDefinition().equals(definition));
	}

	/**
	 * The value a field displays for the given attribute of the given object.
	 *
	 * <p>
	 * An editable field of an attribute with a {@link StorageWithFallback} displays the
	 * {@link StorageWithFallback#getExplicitValue(TLObject, TLStructuredTypePart) explicit value}
	 * only, any other field the value of the attribute.
	 * </p>
	 *
	 * @param object
	 *        The object displayed.
	 * @param part
	 *        The attribute displayed.
	 * @param editable
	 *        Whether the field is editable.
	 */
	public static Object fieldValue(TLObject object, TLStructuredTypePart part, boolean editable) {
		if (editable) {
			StorageWithFallback storage = storage(part);
			if (storage != null) {
				return storage.getExplicitValue(object, part);
			}
		}
		return object.tValue(part);
	}

	/**
	 * Computes the placeholder and the CSS class of the field from the object the field currently
	 * displays.
	 *
	 * <p>
	 * Called when the field is bound to another object, or something else has changed the object.
	 * </p>
	 */
	public void update() {
		_fallback.update();
	}

	/**
	 * The fallback of the displayed attribute, {@code null} if there is none to display.
	 */
	private Fallback compute() {
		TLStructuredTypePart part = _model.getPart();
		StorageWithFallback storage = storage(part);
		TLObject object = _model.getObject();
		if (storage == null || object == null || !object.tValid()) {
			_dependencies = new ReadAttributes();
			return null;
		}

		boolean inherits = storage.canInherit(object.tType());
		boolean explicit = !storage.usesFallback(object, storage.getExplicitValue(object, part));

		Object fallback = null;
		if (inherits && _model.isEditable()) {
			ReadAttributes dependencies = new ReadAttributes();
			OverlayLookup overlays = _edit == null ? null : _edit.overlays();
			fallback = storage.traceFallbackValue(object, part, ObservedComputation.recordAttributes(dependencies),
				overlays);
			_dependencies = dependencies;
		} else {
			_dependencies = new ReadAttributes();
		}
		return new Fallback(storage, inherits, explicit, fallback);
	}

	private void show(Fallback fallback) {
		if (fallback == null) {
			clear();
			return;
		}
		boolean explicit = fallback.explicit();
		StorageWithFallback storage = fallback.storage();
		setFallbackValue(fallback.value());
		_chrome.setStateCssClass(explicit ? storage.getCssExplicit() : storage.getCssFallback());
		_chrome.setResetAction(explicit && fallback.inherits() && _model.isEditable() ? this::reset : null);
		_applied = true;
	}

	private void setFallbackValue(Object fallback) {
		if (_input instanceof InheritedValueDisplay display) {
			display.setFallbackValue(fallback);
		}
	}

	/**
	 * Removes the explicit value of the field, so that the fallback applies again.
	 */
	private void reset() {
		_model.setValue(null);
	}

	/**
	 * Removes the inherited value, the CSS class and the reset action this instance has set.
	 */
	private void clear() {
		if (_applied) {
			setFallbackValue(null);
			_chrome.setStateCssClass(null);
			_chrome.setResetAction(null);
			_applied = false;
		}
	}

	/**
	 * Computes the fallback again when an attribute its last computation read has changed.
	 */
	private void onFieldChanged(TLObject changedObject, TLStructuredTypePart changedPart) {
		if (_disposed) {
			// Notified from a snapshot of the listeners.
			return;
		}
		if (!ReadValues.sameValue(changedObject, changedPart, _model.getObject(), _model.getPart())
			&& _dependencies.contains(changedPart)) {
			update();
		}
	}

	/**
	 * Detaches from the field model and from the edit it follows, and removes what this instance has
	 * set at the field, whose container may display another attribute next.
	 */
	public void dispose() {
		_fallback.dispose();
		_model.removeListener(_modelListener);
		if (_unfollowEdit != null) {
			_unfollowEdit.run();
		}
		_disposed = true;
		clear();
	}

	/**
	 * What the field displays of an attribute with a fallback beside its value.
	 *
	 * @param storage
	 *        The storage of the attribute.
	 * @param inherits
	 *        Whether the fallback value applies to the object without explicit value.
	 * @param explicit
	 *        Whether the attribute has an explicit value.
	 * @param value
	 *        The inherited value an editable field shows, {@code null} for a field that is not
	 *        editable or an attribute that cannot inherit a value.
	 */
	private record Fallback(StorageWithFallback storage, boolean inherits, boolean explicit, Object value) {
		// Pure data.
	}

}
