/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.top_logic.basic.col.Sink;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.view.model.TracedComputationObserver;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.form.TracingScope;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.util.Pointer;

/**
 * Something a control of a form computes from the model and shows - the value of a field, its
 * inherited value, its mode, its unit, its CSS class -, kept up to date with the changes others
 * store.
 *
 * <p>
 * The owner calls {@link #update()} whenever the computation has to run for a reason the owner
 * knows: another object is displayed, a value was entered in the form. In addition, a
 * {@link TracedComputationObserver} runs the computation when a commit changes one of the values it
 * read. The observation lasts while the control is attached and the computation
 * {@link #isObserved() depends on the model}. It begins with a run of the computation, so the
 * control catches up with what was stored while it was not displayed.
 * </p>
 *
 * <p>
 * The computation reports what it reads to the {@link TracingScope} it is called in. A computation
 * opening a scope of its own, to read the values entered in the form, passes its reads on, see
 * {@link #recordAttributes(Set)}.
 * </p>
 *
 * @param <T>
 *        The type of the computed result.
 */
final class ObservedComputation<T> {

	private final ReactControl _control;

	private final Supplier<ModelScope> _modelScope;

	private final BooleanSupplier _dependsOnModel;

	private final Supplier<? extends T> _computation;

	private final BooleanSupplier _allowed;

	private final Consumer<? super T> _display;

	private final TracedComputationObserver<T> _observer;

	private final Runnable _attachListener = this::observe;

	private final Runnable _detachListener = this::stop;

	/** Whether the {@link #_observer} runs the computation on behalf of {@link #update()}. */
	private boolean _updating;

	/**
	 * Creates an {@link ObservedComputation}, which computes nothing before the control is attached
	 * or {@link #update()} is called.
	 *
	 * @param control
	 *        The control whose display depends on the computation.
	 * @param modelScope
	 *        The scope reporting the stored changes, asked when the observation begins. It may
	 *        deliver {@code null} to observe nothing.
	 * @param dependsOnModel
	 *        Whether the computation currently depends on the model at all. Otherwise, nothing is
	 *        observed.
	 * @param computation
	 *        Computes the result without changing the display.
	 * @param allowed
	 *        Asked before a result is displayed that the owner did not {@link #update() request}:
	 *        the commit may have changed the rights on the displayed object as well. May change the
	 *        display when answering {@code false}.
	 * @param display
	 *        Shows the result.
	 */
	ObservedComputation(ReactControl control, Supplier<ModelScope> modelScope, BooleanSupplier dependsOnModel,
			Supplier<? extends T> computation, BooleanSupplier allowed, Consumer<? super T> display) {
		_control = control;
		_modelScope = modelScope;
		_dependsOnModel = dependsOnModel;
		_computation = computation;
		_allowed = allowed;
		_display = display;
		_observer = new TracedComputationObserver<>(computation, this::show);
		control.addAttachListener(_attachListener);
		control.addDetachListener(_detachListener);
	}

	/**
	 * Computes the result now and displays it. While {@link #isObserved() observed}, what the
	 * computation reads this time is observed from then on.
	 */
	void update() {
		if (!isObserved()) {
			_observer.detach();
			_display.accept(_computation.get());
			return;
		}
		boolean before = _updating;
		_updating = true;
		try {
			// Runs the computation, if the observation has begun already; otherwise its begin does.
			_observer.setComputation(_computation);
			_observer.attach(_modelScope.get());
		} finally {
			_updating = before;
		}
	}

	/**
	 * Begins or ends the observation, as {@link #isObserved()} tells. An observation that has begun
	 * already goes on.
	 */
	void observe() {
		if (isObserved()) {
			_observer.attach(_modelScope.get());
		} else {
			_observer.detach();
		}
	}

	/**
	 * Ends the observation until the next {@link #update()} or {@link #observe()}.
	 */
	void stop() {
		_observer.detach();
	}

	/**
	 * Ends the observation for good.
	 */
	void dispose() {
		_control.removeAttachListener(_attachListener);
		_control.removeDetachListener(_detachListener);
		_observer.detach();
	}

	/**
	 * Whether stored changes are to be observed: the control is displayed, and the computation
	 * depends on the model.
	 */
	boolean isObserved() {
		return _control.isAttached() && _dependsOnModel.getAsBoolean();
	}

	private void show(T result) {
		if (_updating || _allowed.getAsBoolean()) {
			_display.accept(result);
		}
	}

	/**
	 * The trace for a {@link TracingScope} a computation opens itself: collects the attributes read
	 * and reports the reads to the scope open now as well, which otherwise would not see them.
	 *
	 * @param attributes
	 *        Receives the attributes read.
	 */
	static Sink<Pointer> recordAttributes(Set<? super TLStructuredTypePart> attributes) {
		TracingScope outerScope = TracingScope.current();
		Sink<Pointer> outerTrace = outerScope == null ? null : outerScope.getTrace();
		return pointer -> {
			attributes.add(pointer.attribute());
			if (outerTrace != null) {
				outerTrace.add(pointer);
			}
		};
	}

}
