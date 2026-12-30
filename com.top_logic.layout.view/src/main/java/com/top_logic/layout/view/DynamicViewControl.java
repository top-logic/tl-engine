/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import java.util.function.Supplier;
import java.util.List;
import java.util.Set;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.equal.ConfigEquality;
import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.view.channel.ChannelBindingConfig;
import com.top_logic.layout.view.channel.InputScript;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.channel.ViewChannel.ChannelListener;
import com.top_logic.layout.view.element.ContentControls;
import com.top_logic.layout.view.element.ReactContentSwapControl;
import com.top_logic.layout.view.model.ChannelObjectObserver;
import com.top_logic.model.TLStructuredType;

/**
 * Server-side control of {@link DynamicViewElement}: shows the view whose configuration the
 * element's expression currently yields, and replaces it when the expression yields another
 * configuration.
 *
 * <p>
 * The expression is evaluated again on a new value of an input channel and on a change of an input
 * object (observed by a {@link ChannelObjectObserver}). The embedded view is rebuilt only when the
 * resulting configuration differs from the shown one by value: an attribute holding a view parses
 * the stored text anew on every read, so an unchanged view comes back as another, equal
 * configuration instance, see {@link #isShown(Object)}. The previously shown view is
 * {@link ContentControls#retire(ReactControl) retired}: it is disposed right away, so that the
 * channel notification that caused the switch does not reach it anymore.
 * </p>
 *
 * <p>
 * While the page of this control is covered by another one, no view is built: the view needed is
 * built when the control is displayed again, see {@link ReactContentSwapControl}. While the
 * expression yields {@code null}, the control is {@link #setHidden(boolean) hidden}, so that it takes
 * no place in its container.
 * </p>
 */
public class DynamicViewControl extends ReactContentSwapControl {

	private final List<ViewChannel> _inputs;

	private final Supplier<Object> _view;

	private final List<ChannelBindingConfig> _bindings;

	private final String _source;

	/** The configuration the shown content was built for. */
	private Object _shownView;

	/**
	 * Creates a new {@link DynamicViewControl}.
	 *
	 * @param context
	 *        The context of the element; the embedded view gets an isolated context derived from it.
	 * @param inputs
	 *        The channels whose values the expression reads.
	 * @param view
	 *        The function computing the configuration of the embedded view from the current values of
	 *        the given channels.
	 * @param bindings
	 *        The channels shared with the embedded view, see {@link ViewBindings#getBindings()}.
	 * @param observedTypes
	 *        Types whose object changes trigger a new evaluation in addition to the input objects
	 *        (may be empty).
	 * @param source
	 *        The name of the element in a message about a view that cannot be shown.
	 */
	public DynamicViewControl(ViewContext context, List<ViewChannel> inputs, Supplier<Object> view,
			List<ChannelBindingConfig> bindings, Set<TLStructuredType> observedTypes, String source) {
		super(context);
		_inputs = inputs;
		_view = view;
		_bindings = bindings;
		_source = source;

		ChannelListener inputListener = (sender, oldValue, newValue) -> update();
		for (ViewChannel input : inputs) {
			Registration registration = input.addListener(inputListener);
			addCleanupAction(registration::dispose);
		}

		ChannelObjectObserver observer = new ChannelObjectObserver(inputs, observedTypes, this::inputObjectChanged);
		addAttachListener(() -> observer.attach(getViewContext().getModelScope()));
		addDetachListener(observer::detach);

		update();
	}

	/**
	 * Evaluates the expression again after a change of an input object, which the shown view is not told
	 * by its channels: it may stay until this control is displayed.
	 */
	private void inputObjectChanged() {
		if (!isDisplayPending()) {
			update();
		}
	}

	@Override
	protected void beforeContentDisplayed() {
		super.beforeContentDisplayed();
		update();
	}

	private void update() {
		if (isDisposed()) {
			return;
		}
		// A denied read shows no view, see InputScript.valueOrNone(...).
		Object view = InputScript.valueOrNone(_view);
		if (hasContent() && isShown(view)) {
			// The same configuration is shown; its content updates itself from its channels.
			return;
		}
		if (isDisplayPending()) {
			dropContent();
			return;
		}
		_shownView = view;

		exchangeContent(build(view), view == null);
	}

	/**
	 * Whether the given result of the expression is the configuration already shown.
	 *
	 * <p>
	 * Compares by identity first, which decides an expression handing out the same instance (a
	 * configuration held by a channel, for instance) without looking into it, and otherwise by the
	 * values of the configurations: a configuration read from an attribute is a fresh instance on
	 * every read.
	 * </p>
	 */
	private boolean isShown(Object view) {
		if (view == _shownView) {
			return true;
		}
		return view instanceof ConfigurationItem config && _shownView instanceof ConfigurationItem shown
			&& ConfigEquality.INSTANCE_ALL_BUT_DERIVED.equals(config, shown);
	}

	private ReactControl build(Object view) {
		if (view == null) {
			return ContentControls.combine(getViewContext(), List.of());
		}
		if (!(view instanceof ViewElement.Config config)) {
			return ViewLoadError.createControl(getViewContext(), _source,
				new IllegalArgumentException("Not a view configuration: " + view));
		}

		ViewElement element;
		try {
			element = ViewLoader.instantiateView(config);
		} catch (ConfigurationException | ConfigurationError ex) {
			// A defective view replaces only itself, the enclosing view keeps rendering.
			Logger.error("Rendering a placeholder for the view that could not be instantiated: " + _source, ex,
				DynamicViewControl.class);
			return ViewLoadError.createControl(getViewContext(), _source, ex);
		}
		return ViewUnitControl.create(getViewContext(), ctx -> {
			// A view not declaring a bound channel is reported like a view that cannot be loaded.
			ViewBindings.checkDeclared(element, _source, ViewBindings.boundChannels(_bindings));
			return (ReactControl) ViewBindings.embeddedContext(ctx, _bindings).createControl(element);
		});
	}

}
