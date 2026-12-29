/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Function;

import com.top_logic.basic.util.ResKey;

/**
 * A {@link BoundFieldModel} reading its value from an object through a function and writing an
 * edited value back through another.
 *
 * <p>
 * The two functions are all that ties the field to the object, so a value no attribute holds - one
 * computed from the object, one stored somewhere else entirely - is edited like any other.
 * </p>
 *
 * <p>
 * Where writing a value can be {@link #setRejectionReason(Function) rejected}, the field goes on
 * showing the rejected value with the reason as its {@link #getInputError() error}, so that the
 * user corrects it instead of entering it again. The object keeps the value it holds, which the
 * field shows again as soon as the rejected value is {@link #discardRejectedInput() discarded}.
 * </p>
 */
public class FunctionFieldModel extends BoundFieldModel {

	private Object _object;

	private final Function<Object, Object> _read;

	private final BiConsumer<Object, Object> _write;

	private Runnable _afterSetValue;

	private BiPredicate<Object, Runnable> _writeGuard;

	private Function<? super RuntimeException, ResKey> _rejectionReason;

	/**
	 * Whether the {@link #getValue() value} of this field was rejected, so that the object holds
	 * another one.
	 */
	private boolean _valueRejected;

	/**
	 * Creates a {@link FunctionFieldModel}.
	 *
	 * @param object
	 *        The object the value is read from and written to.
	 * @param read
	 *        Computes the value the object currently holds.
	 * @param write
	 *        Writes an edited value, receiving the object and the new value.
	 */
	public FunctionFieldModel(Object object, Function<Object, Object> read, BiConsumer<Object, Object> write) {
		super(read.apply(object));
		_object = object;
		_read = read;
		_write = write;
	}

	/**
	 * The object this field reads from and writes to.
	 */
	@Override
	public Object getObject() {
		return _object;
	}

	/**
	 * Binds this field to the given object and shows the value the object holds now, without writing
	 * anything.
	 *
	 * <p>
	 * For a field that stays displayed while its object changes or is replaced by another one standing
	 * for the same thing. A {@link #getRejection() rejected input} stays as well, unless the object
	 * holds the rejected value by now.
	 * </p>
	 *
	 * @param object
	 *        The object to read from and write to.
	 */
	public void rebind(Object object) {
		_object = object;
		if (getInputError() == null) {
			refreshFromObject();
		} else if (_valueRejected && !isObjectDeleted() && Objects.equals(getCachedValue(), readValue())) {
			_valueRejected = false;
			if (getRejectedInput() == null) {
				super.discardRejectedInput();
			}
		}
	}

	/**
	 * Runs the given action after every {@link #setValue(Object)}, when the field shows the value
	 * that was set.
	 *
	 * @param action
	 *        The action to run, e.g. to build what depends on the written value again;
	 *        {@code null} for none.
	 */
	public void setAfterSetValue(Runnable action) {
		_afterSetValue = action;
	}

	/**
	 * Decides around every {@link #setValue(Object)} whether the value is set.
	 *
	 * <p>
	 * The guard receives the {@link #getObject() object} and the setting of the value, which it
	 * runs - e.g. while it holds a lock of the object - or refuses. A refused value is not
	 * written, the field shows the value the object holds again, and the
	 * {@link #setAfterSetValue(Runnable) action after setting a value} does not run.
	 * </p>
	 *
	 * @param guard
	 *        Runs the given setting of the value and answers {@code true}, or answers {@code false}
	 *        without running it; {@code null} to set every value.
	 */
	public void setWriteGuard(BiPredicate<Object, Runnable> guard) {
		_writeGuard = guard;
	}

	/**
	 * Decides which failures of writing a value reject the value.
	 *
	 * <p>
	 * A rejected value is not written, but stays the {@link #getValue() value} of the field, which
	 * has the reason as its {@link #getInputError() error}. Every control therefore shows what the
	 * user has entered, whatever kind of input it is. The {@link #setAfterSetValue(Runnable) action
	 * after setting a value} does not run. Setting a value again, also the rejected one, tries to
	 * write it. The error vanishes when a value is written, when the value the object holds is set,
	 * or when the rejected value is {@link #discardRejectedInput() discarded}.
	 * </p>
	 *
	 * @param reason
	 *        Computes why the value is rejected from the exception thrown by writing it,
	 *        {@code null} for a failure that is no rejection and is thrown to the caller of
	 *        {@link #setValue(Object)}. Passing {@code null} instead of a function throws every
	 *        failure, which is the default.
	 */
	public void setRejectionReason(Function<? super RuntimeException, ResKey> reason) {
		_rejectionReason = reason;
	}

	/**
	 * The value the object holds, or the one whose writing was {@link #setRejectionReason(Function)
	 * rejected} last.
	 */
	@Override
	public Object getValue() {
		return _valueRejected ? getCachedValue() : super.getValue();
	}

	@Override
	public void setValue(Object value) {
		if (_valueRejected && isObjectDeleted()) {
			dropEdit(value);
			return;
		}
		Object shownValue = getValue();
		boolean formerRejected = _valueRejected;
		if (formerRejected) {
			// Whether there is something to write is decided by the value of the object.
			_valueRejected = false;
			setValueInternal(readValue());
		}
		Object heldValue = getValue();

		boolean allowed = false;
		try {
			allowed = guardedSet(shownValue, value);
		} finally {
			if (formerRejected && !_valueRejected) {
				// Also where writing has failed: the field shows the value of the object again.
				super.discardRejectedInput();
				if (Objects.equals(getValue(), heldValue) && !Objects.equals(shownValue, heldValue)) {
					fireValueChanged(shownValue, heldValue);
				}
			}
		}
		if (!allowed) {
			// The input shows the value it was given, which was not written.
			fireIfRewritten(value, heldValue);
			return;
		}
		if (_valueRejected) {
			return;
		}
		Runnable action = _afterSetValue;
		if (action != null) {
			action.run();
		}
	}

	/**
	 * Sets the given value unless the {@link #setWriteGuard(BiPredicate) write guard} refuses it.
	 *
	 * @param shownValue
	 *        The value the field has shown so far.
	 * @return Whether the guard allowed setting the value.
	 */
	private boolean guardedSet(Object shownValue, Object value) {
		Runnable write = () -> setOrReject(shownValue, value);
		if (_writeGuard == null) {
			write.run();
			return true;
		}
		return _writeGuard.test(_object, write);
	}

	/**
	 * Sets the given value, or makes the field show it as rejected, see
	 * {@link #setRejectionReason(Function)}.
	 *
	 * @param shownValue
	 *        The value the field has shown so far.
	 */
	private void setOrReject(Object shownValue, Object value) {
		try {
			super.setValue(value);
		} catch (RejectedWrite ex) {
			Object rejectedValue = ex.getValue();
			_valueRejected = true;
			setValueInternal(rejectedValue);
			setError(ex.getReason());
			if (!Objects.equals(shownValue, rejectedValue)) {
				fireValueChanged(shownValue, rejectedValue);
			}
		}
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * A control reporting the input whose value was {@link #setRejectionReason(Function) rejected}
	 * adds nothing: the field holds the value itself.
	 * </p>
	 */
	@Override
	public void rejectInput(ResKey error, Object input) {
		if (_valueRejected && error.equals(getInputError())) {
			return;
		}
		super.rejectInput(error, input);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * In place of a {@link #setRejectionReason(Function) rejected} value, the field shows the value
	 * the object holds.
	 * </p>
	 */
	@Override
	public void discardRejectedInput() {
		boolean rejected = _valueRejected;
		Object shownValue = getValue();
		_valueRejected = false;
		super.discardRejectedInput();
		if (rejected && !isObjectDeleted()) {
			Object heldValue = readValue();
			setValueInternal(heldValue);
			if (!Objects.equals(shownValue, heldValue)) {
				fireValueChanged(shownValue, heldValue);
			}
		}
	}

	/**
	 * The input this field shows as rejected, for another field of the same value to
	 * {@link #restoreRejection(Rejection) show} in place of this one.
	 *
	 * @return {@code null} without an {@link #getInputError() error} of the input.
	 */
	public Rejection getRejection() {
		ResKey error = getInputError();
		if (error == null) {
			return null;
		}
		return new Rejection(_valueRejected, _valueRejected ? getCachedValue() : null, error, getRejectedInput());
	}

	/**
	 * Makes this field show the given rejected input, taken from another field of the same value.
	 *
	 * <p>
	 * To be called before a control displays this field: a change of the value is not announced.
	 * </p>
	 *
	 * <p>
	 * A rejected value the object holds by now is no longer rejected: the field shows it without an
	 * error, as if it had been entered again.
	 * </p>
	 *
	 * @param rejection
	 *        What the other field {@link #getRejection() showed}.
	 */
	public void restoreRejection(Rejection rejection) {
		boolean stored = rejection.valueRejected() && Objects.equals(rejection.value(), readValue());
		if (stored && rejection.input() == null) {
			return;
		}
		if (rejection.valueRejected() && !stored) {
			_valueRejected = true;
			setValueInternal(rejection.value());
		}
		if (rejection.input() == null) {
			setError(rejection.error());
		} else {
			super.rejectInput(rejection.error(), rejection.input());
		}
	}

	@Override
	protected Object readValue() {
		return _read.apply(_object);
	}

	@Override
	protected void writeValue(Object value) {
		try {
			_write.accept(_object, value);
		} catch (RuntimeException ex) {
			ResKey reason = _rejectionReason == null ? null : _rejectionReason.apply(ex);
			if (reason == null) {
				throw ex;
			}
			throw new RejectedWrite(value, reason, ex);
		}
	}

	/**
	 * An input a {@link FunctionFieldModel} shows as rejected.
	 *
	 * @param valueRejected
	 *        Whether writing a value was {@link FunctionFieldModel#setRejectionReason(Function)
	 *        rejected}.
	 * @param value
	 *        The value whose writing was rejected, {@code null} without one.
	 * @param error
	 *        Why the input is rejected.
	 * @param input
	 *        The {@link FunctionFieldModel#getRejectedInput() input} that is no value, {@code null}
	 *        for a value.
	 */
	public record Rejection(boolean valueRejected, Object value, ResKey error, Object input) {
		// Pure data.
	}

	/**
	 * Reports that writing a value was {@link FunctionFieldModel#setRejectionReason(Function)
	 * rejected}, in contrast to a failure of someone reacting to a written value.
	 */
	private static final class RejectedWrite extends RuntimeException {

		private final transient Object _value;

		private final transient ResKey _reason;

		RejectedWrite(Object value, ResKey reason, RuntimeException cause) {
			super(cause);
			_value = value;
			_reason = reason;
		}

		/** The value that was not written. */
		Object getValue() {
			return _value;
		}

		/** Why the value was rejected. */
		ResKey getReason() {
			return _reason;
		}

	}

}
