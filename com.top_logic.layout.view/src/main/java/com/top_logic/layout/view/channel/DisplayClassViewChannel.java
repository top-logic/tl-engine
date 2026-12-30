/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.responsive.DisplayClass;
import com.top_logic.layout.responsive.DisplayClassModel;
import com.top_logic.layout.responsive.DisplayClassModel.DisplayClassListener;
import com.top_logic.layout.view.form.StateHandler;
import com.top_logic.model.TLClass;
import com.top_logic.model.listen.ModelScope;

/**
 * A read-only {@link ViewChannel} holding the {@link DisplayClass} of a browser window.
 *
 * <p>
 * The value is the {@link DisplayClass#getExternalName() name} of the class. The channel holds the
 * class the window has when the channel is created, and follows the {@link DisplayClassModel} of
 * the window while the view is displayed: {@link #attach(ModelScope)} catches up with a change made
 * in between.
 * </p>
 */
public class DisplayClassViewChannel implements ObservingChannel {

	private final String _name;

	private final TLClass _valueType;

	private final DisplayClassModel _model;

	private final ChannelListeners _listeners = new ChannelListeners(this);

	private final CopyOnWriteArrayList<VetoListener> _vetoListeners = new CopyOnWriteArrayList<>();

	private final DisplayClassListener _displayClassListener = (sender, oldValue, newValue) -> update();

	private String _value;

	/**
	 * Creates a {@link DisplayClassViewChannel}.
	 *
	 * @param name
	 *        The channel name (for error messages and debugging).
	 * @param valueType
	 *        See {@link #getValueType()}, {@code null} for none.
	 * @param model
	 *        The model of the window whose display class the channel holds.
	 */
	public DisplayClassViewChannel(String name, TLClass valueType, DisplayClassModel model) {
		_name = name;
		_valueType = valueType;
		_model = model;
		_value = currentValue();
	}

	@Override
	public TLClass getValueType() {
		return _valueType;
	}

	/**
	 * Begins following the display class of the window.
	 *
	 * @param scope
	 *        Ignored: the display class is no part of the application model.
	 */
	@Override
	public void attach(ModelScope scope) {
		_model.addListener(DisplayClassModel.DISPLAY_CLASS, _displayClassListener);
		update();
	}

	@Override
	public void detach() {
		_model.removeListener(DisplayClassModel.DISPLAY_CLASS, _displayClassListener);
	}

	@Override
	public void release() {
		detach();
	}

	private void update() {
		String oldValue = _value;
		String newValue = currentValue();
		if (!newValue.equals(oldValue)) {
			_value = newValue;
			_listeners.notifyChange(oldValue, newValue);
		}
	}

	private String currentValue() {
		return _model.getDisplayClass().getExternalName();
	}

	@Override
	public Object get() {
		return _value;
	}

	@Override
	public boolean isWritable() {
		return false;
	}

	@Override
	public boolean set(Object newValue) {
		throw new UnsupportedOperationException("Display class channel '" + _name + "' is read-only.");
	}

	@Override
	public Registration addListener(ChannelListener listener) {
		return _listeners.register(listener);
	}

	@Override
	public Registration addGuardListener(ChannelListener listener) {
		return _listeners.registerGuard(listener);
	}

	@SuppressWarnings("deprecation")
	@Override
	@Deprecated
	public void removeListener(ChannelListener listener) {
		_listeners.removeListener(listener);
	}

	@Override
	public List<StateHandler> dirtyHandlers() {
		return VetoCollector.ask(this, _vetoListeners, vetoListener -> vetoListener.checkDirty(this));
	}

	@Override
	public void addVetoListener(VetoListener listener) {
		_vetoListeners.add(listener);
	}

	@Override
	public void removeVetoListener(VetoListener listener) {
		_vetoListeners.remove(listener);
	}

	@Override
	public String toString() {
		return "DisplayClassViewChannel[" + _name + "=" + _value + "]";
	}

}
