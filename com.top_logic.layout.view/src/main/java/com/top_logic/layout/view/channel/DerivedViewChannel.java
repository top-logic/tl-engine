/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.view.form.StateHandler;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.listen.ModelScope;

/**
 * A {@link ViewChannel} whose value is computed from other channels.
 *
 * <p>
 * The derived value is recomputed whenever an input channel takes a new value, and - while the
 * channel is {@link #attach(ModelScope) attached} - whenever one of the objects the inputs hold is
 * edited. An expression reading an attribute of the object on its input channel therefore follows
 * that attribute being stored, although the channel keeps pointing to the same object. Listeners
 * are only notified if the recomputed value is different from the current value (using
 * {@link Objects#equals}).
 * </p>
 *
 * <p>
 * While the channel is detached, its value may be outdated, but it holds no object that is deleted: what
 * is built from {@link #get()} is never built for an object that is gone. Attaching recomputes the value
 * and announces the change.
 * </p>
 *
 * <p>
 * By default, a derived channel is read-only: it is not {@link #isWritable() writable}, and calling
 * {@link #set(Object)} throws {@link UnsupportedOperationException}. When bound with a reverse function via
 * {@link #bind(List, Function, Function)}, the channel becomes bidirectional: setting a value
 * applies the reverse function and propagates the result to the first input channel.
 * </p>
 *
 * <p>
 * A {@link VetoForwarder} from every input channel to this channel makes the unsaved changes of a
 * form bound to the derived value block the write of the input the value is computed from: asking
 * an input reaches the {@link com.top_logic.layout.view.channel.ViewChannel.VetoListener}s
 * registered on this channel. A bidirectional {@link #set(Object)} writes the first input, and
 * therefore passes the same forwarder - the handlers of this channel are asked once, before the
 * input is written.
 * </p>
 *
 * <p>
 * This is a per-session object. The evaluation function is typically compiled once at configuration
 * time (e.g. from a TL-Script expression) and passed in via {@link #bind(List, Function)}.
 * </p>
 */
public class DerivedViewChannel implements ObservingChannel {

	private final String _name;

	private final TLClass _valueType;

	private Object _value;

	private boolean _attached;

	private final ChannelListeners _listeners = new ChannelListeners(this);

	private Function<Object, Object> _reverseFunction;

	private Function<Object[], Object> _evaluator;

	/**
	 * The connection to the input channels, {@code null} while the channel is not bound.
	 */
	private ChannelInputBinding _binding;

	/**
	 * Whether the inputs are being asked on behalf of this channel, which they may reach again where
	 * channels are computed from each other in a cycle.
	 */
	private boolean _followingInputs;

	private final CopyOnWriteArrayList<VetoListener> _vetoListeners = new CopyOnWriteArrayList<>();

	/**
	 * Creates a {@link DerivedViewChannel}.
	 *
	 * @param name
	 *        The channel name (for error messages and debugging).
	 */
	public DerivedViewChannel(String name) {
		this(name, null);
	}

	/**
	 * Creates a {@link DerivedViewChannel} with a declared value type.
	 *
	 * @param name
	 *        The channel name (for error messages and debugging).
	 * @param valueType
	 *        See {@link #getValueType()}, {@code null} for none.
	 */
	public DerivedViewChannel(String name, TLClass valueType) {
		_name = name;
		_valueType = valueType;
	}

	@Override
	public TLClass getValueType() {
		return _valueType;
	}

	@Override
	public List<ViewChannel> getInputs() {
		return _binding == null ? List.of() : _binding.inputs();
	}

	/**
	 * Wires this channel to its input channels, computes the initial value, and attaches change
	 * listeners for automatic recomputation.
	 *
	 * <p>
	 * Listeners registered before are told about the initial value if it differs from the value
	 * held before, {@code null} for a channel bound the first time.
	 * </p>
	 *
	 * <p>
	 * The channel is read-only: calling {@link #set(Object)} throws
	 * {@link UnsupportedOperationException}.
	 * </p>
	 *
	 * @param inputs
	 *        The resolved input channels whose values become positional arguments to the function.
	 * @param evaluator
	 *        A function that takes an array of input values and returns the derived value.
	 */
	public void bind(List<ViewChannel> inputs, Function<Object[], Object> evaluator) {
		bind(inputs, evaluator, null);
	}

	/**
	 * Wires this channel to its input channels with an optional reverse function for bidirectional
	 * propagation.
	 *
	 * <p>
	 * When a non-{@code null} reverse function is given, calling {@link #set(Object)} applies the
	 * reverse function to the written value and sets the result on the first input channel. The
	 * forward function then recomputes this channel's value from the updated input.
	 * </p>
	 *
	 * @param inputs
	 *        The resolved input channels whose values become positional arguments to the forward
	 *        function.
	 * @param evaluator
	 *        A function that takes an array of input values and returns the derived value.
	 * @param reverse
	 *        A function that maps a derived value back to the value for the first input channel, or
	 *        {@code null} for a read-only derived channel.
	 */
	public void bind(List<ViewChannel> inputs, Function<Object[], Object> evaluator,
			Function<Object, Object> reverse) {
		bind(inputs, evaluator, reverse, Set.of());
	}

	/**
	 * Wires this channel to its input channels, additionally observing the given types.
	 *
	 * @param inputs
	 *        The resolved input channels whose values become positional arguments to the forward
	 *        function.
	 * @param evaluator
	 *        A function that takes an array of input values and returns the derived value.
	 * @param reverse
	 *        A function that maps a derived value back to the value for the first input channel, or
	 *        {@code null} for a read-only derived channel.
	 * @param observedTypes
	 *        Types whose object changes recompute the value in addition to the objects the inputs
	 *        hold, which are always observed; empty for a function reading nothing but those
	 *        objects.
	 *
	 * @implNote Connects to the inputs through a {@link ChannelInputBinding}, replacing the one of
	 *           a previous binding.
	 *
	 * @see #attach(ModelScope)
	 */
	public void bind(List<ViewChannel> inputs, Function<Object[], Object> evaluator,
			Function<Object, Object> reverse, Set<TLStructuredType> observedTypes) {
		release();

		_evaluator = evaluator;
		_reverseFunction = reverse;
		_binding = new ChannelInputBinding(_name, this, inputs, observedTypes, this::recompute, this::recompute);
		recompute();
	}

	/**
	 * Unsubscribes from the inputs - the listener recomputing the value and the
	 * {@link VetoForwarder}s - and stops following the objects they hold.
	 */
	@Override
	public void release() {
		_attached = false;
		if (_binding != null) {
			_binding.release();
		}
	}

	/**
	 * Begins following the objects the inputs hold, and recomputes the value for what they are now.
	 */
	@Override
	public void attach(ModelScope scope) {
		_attached = true;
		_binding.attach(scope);
		recompute();
	}

	/**
	 * Stops following the objects the inputs hold.
	 */
	@Override
	public void detach() {
		_attached = false;
		_binding.detach();
	}

	/**
	 * The computed value, without its deleted objects while this channel is detached.
	 */
	@Override
	public Object get() {
		return _attached ? _value : DeletedObjects.withoutDeleted(_value);
	}

	/**
	 * Whether this channel was {@link #bind(List, Function, Function) bound} with a reverse function
	 * mapping a written value back to its first input.
	 */
	@Override
	public boolean isWritable() {
		return _reverseFunction != null;
	}

	@Override
	public boolean set(Object newValue) {
		if (_reverseFunction == null) {
			throw new UnsupportedOperationException("Derived channel '" + _name + "' is read-only.");
		}
		Object sourceValue = _reverseFunction.apply(newValue);
		return getWriteTarget().set(sourceValue);
	}

	/**
	 * The first input for a {@link #isWritable() writable} channel.
	 */
	@Override
	public ViewChannel getWriteTarget() {
		return _reverseFunction == null ? null : _binding.inputs().get(0);
	}

	@Override
	public Registration addListener(ChannelListener listener) {
		return _listeners.register(listener);
	}

	@Override
	public Registration addGuardListener(ChannelListener listener) {
		Registration own = _listeners.registerGuard(listener);
		if (_binding == null || _followingInputs) {
			return own;
		}
		_followingInputs = true;
		try {
			Registration inputs = _binding.addGuardListener(listener);
			return Registration.onDispose(() -> {
				own.dispose();
				inputs.dispose();
			});
		} finally {
			_followingInputs = false;
		}
	}

	@Override
	public Object getUpcomingValue() {
		if (_binding == null || _followingInputs) {
			return _value;
		}
		_followingInputs = true;
		try {
			return _evaluator.apply(_binding.upcomingArguments());
		} finally {
			_followingInputs = false;
		}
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

	private void recompute() {
		Object newValue = _evaluator.apply(_binding.arguments());
		Object oldValue = _value;
		if (!Objects.equals(oldValue, newValue)) {
			_value = newValue;
			_listeners.notifyChange(oldValue, newValue);
		}
	}

	@Override
	public String toString() {
		return "DerivedViewChannel[" + _name + "=" + _value + "]";
	}
}
