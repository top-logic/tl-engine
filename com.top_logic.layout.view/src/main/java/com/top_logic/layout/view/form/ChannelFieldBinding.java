/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.Collection;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.model.TLType;
import com.top_logic.model.annotate.util.ValueNormalizer;

/**
 * Two-way binding between a {@link ViewChannel} and the {@link FieldModel} of an input control.
 *
 * <p>
 * What the user enters becomes the value of the channel, and a value the channel receives from
 * elsewhere appears in the input. This is how a value belonging to the view rather than to a model
 * object is edited - the term a table filters by, the text a search runs on - with no form and no
 * object to hold it.
 * </p>
 *
 * <p>
 * A value chosen from options is represented as a list by the control editing it, whatever the
 * channel holds: a single-valued selection is unwrapped on its way to the channel and wrapped again
 * on its way back, so the channel holds the value itself and not a list of one.
 * </p>
 *
 * <p>
 * The field and the channel always agree: a value the channel refuses - because a form with unsaved
 * changes depends on it, or for good - does not stay in the field, which shows the value of the
 * channel again. If the user gives the unsaved changes up, the entered value is written and appears
 * in the field with it.
 * </p>
 */
public class ChannelFieldBinding {

	private final ViewChannel _channel;

	private final AbstractFieldModel _field;

	private final UnaryOperator<List<Object>> _toOptions;

	private final boolean _multiple;

	private boolean _transferring;

	/** Whether the current value of the {@link #_field} was received from the {@link #_channel}. */
	private boolean _channelValue = true;

	private Consumer<Object> _commitListener;

	/** @see #setCommitListener(Consumer, BooleanSupplier) */
	private BooleanSupplier _finished = () -> true;

	/** The registration on the {@link #_channel}, after {@link #start() starting}. */
	private Registration _channelRegistration = Registration.NONE;

	private final FieldModelListener _fieldListener = new FieldModelListener() {
		@Override
		public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
			toChannel(newValue);
		}

		@Override
		public void onEditabilityChanged(FieldModel source, boolean editable) {
			// The value alone is shared with the channel; who may change it is decided by the
			// element owning the input.
		}

		@Override
		public void onValidationChanged(FieldModel source) {
			// Only a value that was accepted reaches the field, and therefore the channel.
		}
	};

	private ChannelFieldBinding(ViewChannel channel, AbstractFieldModel field,
			UnaryOperator<List<Object>> toOptions, boolean multiple) {
		_channel = channel;
		_field = field;
		_toOptions = toOptions;
		_multiple = multiple;
	}

	/**
	 * Binds the given channel to the given field model in both directions.
	 *
	 * <p>
	 * The field takes over the current value of the channel before it starts to follow it, so the
	 * input shows what the channel holds from the moment it appears.
	 * </p>
	 *
	 * @param channel
	 *        The channel holding the edited value.
	 * @param field
	 *        The field model of the control editing it.
	 * @param selection
	 *        Whether the value is chosen from options, which the control represents as a list.
	 * @param multiple
	 *        Whether the channel holds a collection of values rather than a single one.
	 * @return The binding, to be {@link #dispose() disposed} when the control goes away.
	 */
	public static ChannelFieldBinding bind(ViewChannel channel, AbstractFieldModel field, boolean selection,
			boolean multiple) {
		return start(new ChannelFieldBinding(channel, field, selection ? UnaryOperator.identity() : null, multiple));
	}

	/**
	 * Binds the given channel to the given field model choosing a value of the given type from
	 * options.
	 *
	 * <p>
	 * A number the channel holds is shown as the option of the same value, whatever Java type the
	 * expression producing it gave it, see {@link AttributeOptions#numbersOfType(TLType, Collection)}.
	 * </p>
	 *
	 * @param channel
	 *        The channel holding the edited value.
	 * @param field
	 *        The field model of the control editing it.
	 * @param type
	 *        The model type of the options.
	 * @param multiple
	 *        Whether the channel holds a collection of values rather than a single one.
	 * @return The binding, to be {@link #dispose() disposed} when the control goes away.
	 */
	public static ChannelFieldBinding bindSelection(ViewChannel channel, AbstractFieldModel field, TLType type,
			boolean multiple) {
		return start(new ChannelFieldBinding(channel, field,
			values -> AttributeOptions.numbersOfType(type, values), multiple));
	}

	private static ChannelFieldBinding start(ChannelFieldBinding binding) {
		binding.start();
		return binding;
	}

	private void start() {
		Object initial = fieldValue(_channel.get());
		_field.setValue(initial);
		// What the channel holds when the input appears is the value the input has by default, so
		// an input that was never touched does not report itself as changed.
		_field.setDefaultValue(initial);
		_field.addListener(_fieldListener);
		_channelRegistration = _channel.addListener((sender, oldValue, newValue) -> toField(newValue));
	}

	/**
	 * Registers the listener reporting a value the user entered, after it has been written to the
	 * channel.
	 *
	 * <p>
	 * Only a value the user produced is reported: a value the channel receives from elsewhere
	 * reaches the field through this binding and is not a commit. The listener therefore sees each
	 * choice the user makes in a field that is clicked or picked from - a checkbox, a dropdown, a
	 * date picker - which is where every value change is already the finished value.
	 * </p>
	 *
	 * @param listener
	 *        Receives the committed channel value, or {@code null} to stop reporting commits.
	 */
	public void setCommitListener(Consumer<Object> listener) {
		setCommitListener(listener, () -> true);
	}

	/**
	 * Registers the {@link #setCommitListener(Consumer) commit listener} of a field that also changes
	 * its value while the user is still entering it.
	 *
	 * @param listener
	 *        Receives the committed channel value, or {@code null} to stop reporting commits.
	 * @param finished
	 *        Whether the value the user is just producing is a finished one. Asked at the change of the
	 *        field, also if the value is written later, after a question about unsaved changes. An
	 *        unfinished value is written, but not reported.
	 */
	public void setCommitListener(Consumer<Object> listener, BooleanSupplier finished) {
		_commitListener = listener;
		_finished = finished;
	}

	/**
	 * Whether the current value of the field was received from the channel, rather than entered by
	 * the user.
	 *
	 * <p>
	 * A value the user enters may be replaced by one from the channel while the listeners of the
	 * field are still being told about the entered one: the {@link #setCommitListener(Consumer)
	 * commit listener} may write to the channel. The answer is about the value the field holds at
	 * the time of the call, not about the value a listener is being told about.
	 * </p>
	 */
	public boolean isChannelValue() {
		return _channelValue;
	}

	/**
	 * Detaches this binding from the channel and the field.
	 */
	public void dispose() {
		_channelRegistration.dispose();
		_field.removeListener(_fieldListener);
	}

	/**
	 * Hands a value the channel received to the field.
	 *
	 * <p>
	 * The field shows the value as the channel holds it: only a value the user enters is
	 * {@link AbstractFieldModel#getNormalizer() normalized}.
	 * </p>
	 */
	private void toField(Object channelValue) {
		if (_transferring) {
			return;
		}
		_transferring = true;
		_channelValue = true;
		ValueNormalizer normalizer = _field.getNormalizer();
		_field.setNormalizer(null);
		try {
			_field.setValue(fieldValue(channelValue));
		} finally {
			_field.setNormalizer(normalizer);
			_transferring = false;
		}
	}

	/**
	 * Hands a value the user entered to the channel.
	 *
	 * <p>
	 * If the channel refuses the value, the field takes back the value the channel holds, before
	 * the refusal is passed on. A refusal that asks about unsaved changes is retried as a whole, so
	 * that the value is reported as committed once it is written.
	 * </p>
	 */
	private void toChannel(Object fieldValue) {
		if (_transferring) {
			return;
		}
		Object value = channelValue(fieldValue);
		boolean finished = _finished.getAsBoolean();
		try {
			write(value);
		} catch (ChannelVetoException ex) {
			toField(_channel.get());
			throw finished ? ex.followedBy(() -> reportCommit(value)) : ex;
		} catch (RuntimeException ex) {
			toField(_channel.get());
			throw ex;
		}
		if (finished) {
			reportCommit(value);
		}
	}

	private void write(Object value) {
		_transferring = true;
		_channelValue = false;
		try {
			_channel.set(value);
		} finally {
			_transferring = false;
		}
	}

	private void reportCommit(Object value) {
		Consumer<Object> listener = _commitListener;
		if (listener != null) {
			listener.accept(value);
		}
	}

	/**
	 * The given channel value in the representation the control expects.
	 */
	private Object fieldValue(Object channelValue) {
		if (_toOptions == null) {
			return channelValue;
		}
		return _toOptions.apply(SelectionValues.selection(channelValue));
	}

	/**
	 * The given field value in the representation the channel carries.
	 */
	private Object channelValue(Object fieldValue) {
		if (_toOptions == null) {
			return fieldValue;
		}
		return SelectionValues.value(fieldValue, _multiple);
	}

}
