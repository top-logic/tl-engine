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
import com.top_logic.model.form.definition.FormVisibility;
import com.top_logic.model.security.ModelAccessRights;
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

	private ObjectFieldsControl _control;

	/** Keeps {@link #_computed} up to date with commits. */
	private ObservedComputation<TLObject> _computation;

	/** The object computed last. */
	private TLObject _computed;

	/** Whether {@link #compute()} is running, whose caller uses the result itself. */
	private boolean _computing;

	/** Whether the form has an object, so that something may be displayed. */
	private boolean _active;

	/** The object {@link #_visible} was decided for, {@code null} for none. */
	private TLObject _checked;

	/** Whether the user may see {@link #_checked}. */
	private boolean _visible;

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
		_control = control;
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
		_registrations.add(Registration.onDispose(control.getFormControl().rights().follow(this::recheckRights)));
	}

	/**
	 * The form, if the fields hold input that is lost when they display another object.
	 */
	private List<StateHandler> unsavedInput() {
		FormControl form = _control.getFormControl();
		return _control.contentHoldsInput() && form.isDirty() ? List.of(form) : List.of();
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
			_control.onSourceChanged();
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

	@Override
	Target resolve(TLObject owner, boolean editMode) {
		_active = existing(owner) != null;
		if (!_active) {
			_checked = null;
			return Target.NONE;
		}
		compute();
		TLObject object = object(owner);
		_checked = object;
		if (object == null) {
			return Target.NONE;
		}
		_visible = isVisible(object);
		return new Target(object, _visible ? FormVisibility.EDITABLE : FormVisibility.HIDDEN, object.tType());
	}

	@Override
	TLObject object(TLObject owner) {
		if (existing(owner) == null) {
			return null;
		}
		TLObject edited = _control.objectWithInput();
		return edited != null ? edited : existing(_computed);
	}

	/**
	 * Whether the current user may see the given object.
	 */
	private static boolean isVisible(TLObject object) {
		ModelAccessRights rights = ModelAccessRights.getInstance();
		TLObject edited = TLFormObjectBase.editedObject(object);
		return rights.isDiscoverAllowed(edited) && rights.isReadAllowed(edited);
	}

	/**
	 * Follows a change of the rights of the user after a commit.
	 *
	 * <p>
	 * A computation may have yielded no object, because the user could not discover it.
	 * </p>
	 *
	 * @return Whether another object is displayed, or the object is not displayed any longer.
	 */
	private boolean recheckRights() {
		if (!_active) {
			return false;
		}
		boolean changed;
		if (_checked == null) {
			compute();
			changed = existing(_computed) != null;
		} else {
			changed = _checked.tValid() && isVisible(_checked) != _visible;
		}
		if (changed) {
			_control.onSourceChanged();
		}
		return changed;
	}

	@Override
	void disconnect() {
		_registrations.forEach(Registration::dispose);
		_registrations.clear();
		_computation.dispose();
	}

}
