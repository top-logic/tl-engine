/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.channel;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.model.TLClass;

/**
 * {@link ChannelFactory} creating {@link DisplayClassViewChannel}s for the window a view is shown
 * in.
 */
public class DisplayClassChannelFactory implements ChannelFactory {

	private final String _name;

	private final TLClass _valueType;

	/**
	 * Creates a {@link DisplayClassChannelFactory} from configuration.
	 */
	@CalledByReflection
	public DisplayClassChannelFactory(InstantiationContext context, DisplayClassChannelConfig config) {
		_name = config.getName();
		_valueType = ChannelFactory.resolveValueType(context, config);
	}

	@Override
	public ViewChannel createChannel(ViewContext context) {
		return new DisplayClassViewChannel(_name, _valueType, context.getDisplayClassModel());
	}

}
