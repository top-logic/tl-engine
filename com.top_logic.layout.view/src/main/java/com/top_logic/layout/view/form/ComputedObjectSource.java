/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.channel.ViewChannel.VetoListener;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.form.definition.FormVisibility;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link ObjectFieldsSource} computing an object the form's object need not refer to, from the values
 * of channels.
 *
 * <p>
 * The object is displayed if the user may discover and read it. There is no reference whose
 * visibility would apply. A computation reading a value the user must not read yields no object.
 * </p>
 *
 * <p>
 * The object is computed again when a channel takes a new value, and when a commit changes a value
 * the computation read. While the displayed fields hold unsaved input, the form asks the user before
 * a channel is written. A change that cannot be asked for - a commit, or a channel dropping a
 * deleted object - leaves the edited object in place until its input is saved or discarded.
 * </p>
 */
public class ComputedObjectSource extends ObjectFieldsSource {

	private final List<ViewChannel> _inputs;

	private final Supplier<?> _function;

	/** Keeps {@link #_computed} up to date with commits. */
	private ObservedComputation<TLObject> _computation;

	/** The object computed last. */
	private TLObject _computed;

	/** Whether {@link #compute()} is running, whose caller uses the result itself. */
	private boolean _computing;

	/** Whether the form has an object, so that something may be displayed. */
	private boolean _active;

	private final List<Registration> _registrations = new ArrayList<>();

	/**
	 * Creates a {@link ComputedObjectSource}.
	 *
	 * @param inputs
	 *        The channels the function reads.
	 * @param function
	 *        Computes the object from the current values of the channels: a {@link TLObject}, or
	 *        {@code null} for none.
	 */
	public ComputedObjectSource(List<ViewChannel> inputs, Supplier<?> function) {
		_inputs = inputs;
		_function = function;
	}

	@Override
	void connect(ObjectFieldsControl control) {
		super.connect(control);
		_computation = new ObservedComputation<>(control, control::getModelScope, () -> true, this::evaluate,
			() -> true, this::onComputed);
		_registrations.add(ChannelInputs.observe(_inputs, control::onSourceChanged));

		VetoListener veto = (sender, oldValue, newValue) -> unsavedInput();
		Set<ViewChannel> distinct = Collections.newSetFromMap(new IdentityHashMap<>());
		for (ViewChannel input : _inputs) {
			if (distinct.add(input)) {
				input.addVetoListener(veto);
				_registrations.add(Registration.onDispose(() -> input.removeVetoListener(veto)));
			}
		}
	}

	/**
	 * The form, if the fields hold input that is lost when they display another object.
	 */
	private List<StateHandler> unsavedInput() {
		FormControl form = control().getFormControl();
		return control().contentHoldsInput() && form.isDirty() ? List.of(form) : List.of();
	}

	private TLObject evaluate() {
		Object value = InputScript.valueOrNone(_function);
		if (value instanceof Collection<?> collection && collection.size() < 2) {
			value = collection.isEmpty() ? null : collection.iterator().next();
		}
		if (value == null || value instanceof TLObject) {
			return (TLObject) value;
		}
		throw new TopLogicException(I18NConstants.ERROR_OBJECT_FIELDS_NEED_SINGLE_OBJECT);
	}

	private void onComputed(TLObject object) {
		boolean changed = object != _computed;
		_computed = object;
		if (changed && !_computing) {
			control().onSourceChanged();
		}
	}

	private void compute() {
		boolean before = _computing;
		_computing = true;
		try {
			_computation.update();
		} finally {
			_computing = before;
		}
	}

	/**
	 * The object is independent of the one of the form, whose lock therefore does not protect it.
	 */
	@Override
	boolean isLocked() {
		return true;
	}

	@Override
	Target resolve(TLObject owner, boolean editMode) {
		_active = existing(owner) != null;
		if (_active) {
			compute();
		}
		TLObject object = object(owner);
		boolean visible = checkVisible(object);
		return object == null ? Target.NONE
			: new Target(object, visible ? FormVisibility.EDITABLE : FormVisibility.HIDDEN, object.tType());
	}

	@Override
	TLObject currentObject(TLObject owner) {
		return _computed;
	}

	/**
	 * No reference leads to the object, so that the user must be allowed to read the object itself.
	 */
	@Override
	boolean isVisible(TLObject object) {
		return super.isVisible(object)
			&& ModelAccessRights.getInstance().isReadAllowed(TLFormObjectBase.editedObject(object));
	}

	/**
	 * A computation may have yielded no object, because the user could not discover it.
	 */
	@Override
	boolean recheckMissing() {
		if (!_active) {
			return false;
		}
		compute();
		return existing(_computed) != null;
	}

	@Override
	void disconnect() {
		super.disconnect();
		_registrations.forEach(Registration::dispose);
		_registrations.clear();
		_computation.dispose();
	}

}
