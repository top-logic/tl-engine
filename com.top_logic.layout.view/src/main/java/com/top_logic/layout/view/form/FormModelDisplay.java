/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.HashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ModelDisplay;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.form.TracingScope;

/**
 * {@link ModelDisplay} of a control in a {@link FormControl}: the control shows the objects as they
 * are currently edited in the form.
 *
 * <p>
 * A computation reads the values entered in the form. It is run again when an attribute it has read
 * is changed in the form, in whatever field or row, and when a commit changes a value it has read,
 * see {@link ObservedComputation}.
 * </p>
 */
final class FormModelDisplay implements ModelDisplay {

	private final FormControl _form;

	private final BooleanSupplier _allowed;

	/**
	 * Creates a {@link FormModelDisplay}.
	 *
	 * @param form
	 *        The form the control is displayed in.
	 * @param allowed
	 *        Whether the user may still see what the control displays. Asked before a result is
	 *        displayed that was computed again because of a commit.
	 */
	FormModelDisplay(FormControl form, BooleanSupplier allowed) {
		_form = form;
		_allowed = allowed;
	}

	@Override
	public <T> T read(Supplier<? extends T> computation) {
		return read(computation, new HashSet<>());
	}

	private <T> T read(Supplier<? extends T> computation, Set<TLStructuredTypePart> attributes) {
		try (TracingScope scope =
			TracingScope.open(ObservedComputation.recordAttributes(attributes), _form.getValidationModel())) {
			return computation.get();
		}
	}

	@Override
	public <T> Runnable observe(ReactControl control, Supplier<? extends T> computation,
			Consumer<? super T> display) {
		Set<TLStructuredTypePart> attributes = new HashSet<>();
		ObservedComputation<T> observed =
			new ObservedComputation<>(control, _form::getModelScope, () -> true, () -> {
				attributes.clear();
				return read(computation, attributes);
			}, _allowed, display);
		FormControl.FieldChangeListener listener = changed -> {
			// A form notifies a snapshot of its listeners, so a control just removed is still reached.
			if (control.isAttached() && attributes.contains(changed)) {
				observed.update();
			}
		};
		control.addAttachListener(() -> _form.addFieldChangeListener(listener));
		control.addDetachListener(() -> _form.removeFieldChangeListener(listener));
		return observed::update;
	}

}
