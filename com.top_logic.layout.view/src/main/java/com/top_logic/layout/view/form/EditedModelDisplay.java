/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ModelDisplay;
import com.top_logic.layout.view.model.AnyChangeObserver;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.form.TracingScope;

/**
 * {@link ModelDisplay} of a control in an edit - of a form, or of a table editing its rows itself:
 * the control shows the objects as they are currently edited.
 *
 * <p>
 * A computation reads the values entered. It is run again when an attribute it has read is changed
 * in the edit, in whatever field or row, and when a commit changes a value it has read, see
 * {@link ObservedComputation}. The rights of the user on the displayed objects are no such values:
 * a change of any object may give or take them. The result is therefore compared with the displayed
 * one after each commit.
 * </p>
 */
final class EditedModelDisplay implements ModelDisplay {

	private final AttributeChanges _changes;

	private final BooleanSupplier _allowed;

	/**
	 * Creates a {@link EditedModelDisplay}.
	 *
	 * @param changes
	 *        The edit the control is displayed in.
	 * @param allowed
	 *        Whether the user may still see what the control displays. Asked before a result is
	 *        displayed that was computed again because of a commit.
	 */
	EditedModelDisplay(AttributeChanges changes, BooleanSupplier allowed) {
		_changes = changes;
		_allowed = allowed;
	}

	@Override
	public <T> T read(Supplier<? extends T> computation) {
		return read(computation, new HashSet<>());
	}

	private <T> T read(Supplier<? extends T> computation, Set<TLStructuredTypePart> attributes) {
		try (TracingScope scope =
			TracingScope.open(ObservedComputation.recordAttributes(attributes), _changes.overlays())) {
			return computation.get();
		}
	}

	@Override
	public <T> Runnable observe(ReactControl control, Supplier<? extends T> computation,
			Consumer<? super T> display) {
		Set<TLStructuredTypePart> attributes = new HashSet<>();
		Object[] displayed = new Object[1];
		ObservedComputation<T> observed =
			new ObservedComputation<>(control, () -> control.getReactContext().getModelScope(), () -> true, () -> {
				attributes.clear();
				return read(computation, attributes);
			}, _allowed, result -> {
				displayed[0] = result;
				display.accept(result);
			});
		AnyChangeObserver rights = new AnyChangeObserver(() -> {
			if (control.isAttached() && _allowed.getAsBoolean() && !Objects.equals(read(computation), displayed[0])) {
				observed.update();
			}
		});
		FormControl.FieldChangeListener listener = changed -> {
			// A notification in progress still reaches a control just removed.
			if (control.isAttached() && attributes.contains(changed)) {
				observed.update();
			}
		};
		Runnable[] registration = new Runnable[1];
		control.addAttachListener(() -> {
			registration[0] = _changes.observe(listener);
			rights.attach(control.getReactContext().getModelScope());
		});
		control.addDetachListener(() -> {
			registration[0].run();
			rights.detach();
		});
		return observed::update;
	}

}
