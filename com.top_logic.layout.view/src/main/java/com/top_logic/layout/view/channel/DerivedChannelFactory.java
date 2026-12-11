/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import java.util.List;
import java.util.function.Function;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.model.ObservedTypes;
import com.top_logic.model.TLClass;
import com.top_logic.model.util.TLModelPartRef;

/**
 * {@link ChannelFactory} for derived (computed, read-only) channels.
 *
 * <p>
 * Creates the functions of the channel once at configuration parse time. Per-session, creates a
 * {@link DerivedViewChannel} and, when binding it, resolves the input channel references and the
 * observed types, so that the channel recomputes on input changes and, while displayed, on changes
 * of the observed objects.
 * </p>
 */
public class DerivedChannelFactory implements ChannelFactory {

	private final String _name;

	private final TLClass _valueType;

	private final List<InputRef> _inputRefs;

	private final InputFunction _function;

	private final ItemFunction _reverse;

	private final List<TLModelPartRef> _observedTypeRefs;

	/**
	 * Creates a {@link DerivedChannelFactory} from configuration.
	 *
	 * <p>
	 * The functions are created here (config time) and shared across all sessions.
	 * </p>
	 */
	@CalledByReflection
	public DerivedChannelFactory(InstantiationContext context, DerivedChannelConfig config) {
		_name = config.getName();
		_valueType = ChannelFactory.resolveValueType(context, config);
		_inputRefs = config.getInputs();
		_function = context.getInstance(config.getExpr());
		_reverse = context.getInstance(config.getReverse());
		_observedTypeRefs = config.getObservedTypes();
	}

	@Override
	public ViewChannel createChannel(ViewContext context) {
		return new DerivedViewChannel(_name, _valueType);
	}

	@Override
	public void bindChannel(ViewContext context, ViewChannel channel) {
		List<ViewChannel> inputs = ChannelInputs.resolve(context, _inputRefs);
		InputValues values = ChannelInputs.values(_inputRefs, inputs);
		Function<Object, Object> reverse = _reverse != null ? value -> _reverse.apply(values, value) : null;
		((DerivedViewChannel) channel).bind(inputs, ChannelInputs.evaluator(_inputRefs, _function), reverse,
			ObservedTypes.resolve(_observedTypeRefs));
	}
}
