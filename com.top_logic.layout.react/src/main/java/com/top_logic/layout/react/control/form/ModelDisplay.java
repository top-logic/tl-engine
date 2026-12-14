/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.form;

import java.util.function.Consumer;
import java.util.function.Supplier;

import com.top_logic.basic.col.Sink;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.form.TracingScope;
import com.top_logic.model.util.Pointer;

/**
 * Reads what a control displays from the model on behalf of the place the control is displayed in.
 *
 * <p>
 * A control displaying objects shows more than the value of its field: the labels of the objects,
 * their order, their images. All of them are computed from the model and may change while the value
 * stays the same. Only the place of the control knows what these computations have to see - a form
 * shows its objects as they are currently edited - and when they have to run again. The control
 * therefore leaves them to a {@link ModelDisplay}; {@link #PLAIN} reads the stored objects and
 * observes nothing.
 * </p>
 */
public interface ModelDisplay {

	/**
	 * Reads the stored objects. A computation runs only when the control asks for it.
	 */
	ModelDisplay PLAIN = new ModelDisplay() {
		@Override
		public <T> T read(Supplier<? extends T> computation) {
			return computation.get();
		}

		@Override
		public <T> Runnable observe(ReactControl control, Supplier<? extends T> computation,
				Consumer<? super T> display) {
			return () -> display.accept(computation.get());
		}
	};

	/**
	 * The display of a control created in the {@link TracingScope} open now: the control reads the
	 * objects through the overlays of that scope for all its life, and reports what it reads to the
	 * scope's trace. {@link #PLAIN} without such a scope.
	 *
	 * <p>
	 * A cell built to show the objects as they are edited shows them so as well when the cell
	 * computes its display again later on.
	 * </p>
	 */
	static ModelDisplay ofCurrentScope() {
		TracingScope current = TracingScope.current();
		if (current == null || current.getOverlays() == null) {
			return PLAIN;
		}
		Sink<Pointer> trace = current.getTrace();
		OverlayLookup overlays = current.getOverlays();
		return new ModelDisplay() {
			@Override
			public <T> T read(Supplier<? extends T> computation) {
				try (TracingScope scope = TracingScope.open(trace, overlays)) {
					return computation.get();
				}
			}

			@Override
			public <T> Runnable observe(ReactControl control, Supplier<? extends T> computation,
					Consumer<? super T> display) {
				return () -> display.accept(read(computation));
			}
		};
	}

	/**
	 * Runs the given computation once, seeing the objects as they are displayed.
	 */
	<T> T read(Supplier<? extends T> computation);

	/**
	 * Displays the result of a computation, as long as the given control lives.
	 *
	 * @param control
	 *        The control displaying the result.
	 * @param computation
	 *        Computes what is displayed, without changing the display. It is run again when a value
	 *        it has read changes while the control is displayed, and when the control is displayed
	 *        (again).
	 * @param display
	 *        Shows the result of the computation.
	 * @return Runs the computation and displays its result. To be called whenever the computation
	 *         has to run for a reason the control knows, also for the first time.
	 */
	<T> Runnable observe(ReactControl control, Supplier<? extends T> computation, Consumer<? super T> display);

}
