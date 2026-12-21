/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.model;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.model.form.TracingScope;
import com.top_logic.model.listen.ModelChangeEvent;
import com.top_logic.model.listen.ModelListener;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.listen.ObservedObjects;
import com.top_logic.model.util.Pointer;

/**
 * Keeps the result of a computation up to date with exactly the attribute values the computation
 * reads.
 *
 * <p>
 * A display deciding by a computation over the model - whether an object may be edited, for
 * instance, as an access check and a configured condition decide it - must follow a commit that
 * changes one of the values the decision is based on, and should not recompute on any other commit.
 * The observer runs the computation in a {@link TracingScope} that records every attribute read as
 * {@link Pointer}, and registers a listener for each object read on the {@link ModelScope}. When a
 * commit changes one of the read attributes, or deletes one of the read objects, the computation is
 * run again, its reads are recorded anew, the listeners are pointed at the objects read now, and
 * the callback receives the new result.
 * </p>
 *
 * <p>
 * A {@link ModelChangeEvent} names the changed objects, not their changed attributes. The observer
 * therefore remembers the value of each attribute read and, when an object read is reported as
 * updated, compares the current values of its read attributes with the remembered ones: the
 * computation runs again only if one of them differs. A change of an attribute the computation did
 * not read, and a change of an object it did not read, run nothing.
 * </p>
 *
 * <p>
 * Only attribute reads are observed. A computation depending on something else - the result of a
 * query for all instances of a type, state cached outside the model - is not recomputed when that
 * changes.
 * </p>
 *
 * <p>
 * While detached, nothing is registered and no change is seen. {@link #attach(ModelScope)} therefore
 * runs the computation once and hands its result to the callback, which catches up with every
 * change made since the result was last decided.
 * </p>
 *
 * @param <T>
 *        The type of the computed result.
 *
 * @see AnyChangeObserver
 * @see ChannelObjectObserver
 */
public final class TracedComputationObserver<T> implements ModelListener {

	private final Consumer<? super T> _onChange;

	private Supplier<? extends T> _computation;

	/**
	 * The objects read by the last run of the computation.
	 */
	private final ObservedObjects _observedObjects = new ObservedObjects(this);

	/**
	 * The values of the attributes read by the last run of the computation.
	 */
	private ReadValues _readValues = new ReadValues(null);

	private T _result;

	private boolean _attached;

	/**
	 * Creates a {@link TracedComputationObserver}.
	 *
	 * @param computation
	 *        The computation whose result is observed. It is run when the observation begins, and
	 *        again after each commit changing a value it read.
	 * @param onChange
	 *        Receives the result of each run of the computation.
	 */
	public TracedComputationObserver(Supplier<? extends T> computation, Consumer<? super T> onChange) {
		_computation = computation;
		_onChange = onChange;
	}

	/**
	 * Observes a computation in the {@link ViewContext#getModelScope() model scope} of the given
	 * context for exactly as long as the given control is attached.
	 *
	 * @param control
	 *        The control whose display depends on the computation. The observation ends when it is
	 *        cleaned up.
	 * @param context
	 *        The context providing the model scope.
	 * @param computation
	 *        See {@link #TracedComputationObserver(Supplier, Consumer)}.
	 * @param onChange
	 *        See {@link #TracedComputationObserver(Supplier, Consumer)}.
	 * @return The observer, through which the computation can be exchanged with
	 *         {@link #setComputation(Supplier)}.
	 */
	public static <T> TracedComputationObserver<T> bind(ReactControl control, ViewContext context,
			Supplier<? extends T> computation, Consumer<? super T> onChange) {
		TracedComputationObserver<T> observer = new TracedComputationObserver<>(computation, onChange);
		control.addAttachListener(() -> observer.attach(context.getModelScope()));
		control.addDetachListener(observer::detach);
		control.addCleanupAction(observer::detach);
		return observer;
	}

	/**
	 * Begins observing on the given scope: runs the computation and hands its result to the
	 * callback.
	 *
	 * <p>
	 * Idempotent: observing again while observing changes nothing.
	 * </p>
	 *
	 * @param scope
	 *        The scope the listeners for the read objects are registered on; {@code null} for a
	 *        display built outside a browser window, which observes nothing but stays consistent -
	 *        it can be detached and attached like any other.
	 */
	public void attach(ModelScope scope) {
		if (_attached) {
			return;
		}
		_attached = true;
		_observedObjects.attach(scope);
		recompute();
	}

	/**
	 * Stops observing, removing every registered listener.
	 *
	 * <p>
	 * Idempotent: stopping again while not observing changes nothing.
	 * </p>
	 */
	public void detach() {
		if (!_attached) {
			return;
		}
		_attached = false;
		_observedObjects.detach();
	}

	/**
	 * Exchanges the observed computation.
	 *
	 * <p>
	 * While attached, the given computation is run at once, the observation is pointed at what it
	 * reads, and its result is handed to the callback. While detached, it is run by the next
	 * {@link #attach(ModelScope)}.
	 * </p>
	 *
	 * @param computation
	 *        The computation to observe from now on.
	 */
	public void setComputation(Supplier<? extends T> computation) {
		_computation = computation;
		if (_attached) {
			recompute();
		}
	}

	/**
	 * The result of the last run of the computation, {@code null} before the first run.
	 */
	public T getResult() {
		return _result;
	}

	/**
	 * Runs the computation again, if the given change deleted one of the objects it read or changed
	 * one of the attribute values it read.
	 */
	@Override
	public void notifyChange(ModelChangeEvent event) {
		if (!_attached) {
			return;
		}
		if (_readValues.affectedBy(event)) {
			recompute();
		}
	}

	/**
	 * Runs the computation in a recording {@link TracingScope}, points the observation at what it
	 * read, and hands the result to the callback.
	 */
	private void recompute() {
		Set<Pointer> trace = new LinkedHashSet<>();
		T result;
		try (TracingScope scope = TracingScope.open(trace::add, null)) {
			result = _computation.get();
		}

		_readValues = new ReadValues(null);
		_readValues.remember(trace);
		_observedObjects.observe(_readValues.objects());

		_result = result;
		_onChange.accept(result);
	}

}
