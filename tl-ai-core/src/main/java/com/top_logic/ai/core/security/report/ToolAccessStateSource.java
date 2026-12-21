/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security.report;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelSink;
import com.top_logic.layout.view.channel.ChannelSource;

/**
 * Tells a view which tool access policy is saved and which one is applied, each time it is displayed.
 */
/*
 * The policy is edited and its service restarted in another view. Reading the state when the view is
 * displayed again is what keeps it from showing the answers from before that restart.
 */
public class ToolAccessStateSource extends AbstractConfiguredInstance<ToolAccessStateSource.Config>
		implements ChannelSource {

	/**
	 * Configuration of a {@link ToolAccessStateSource}.
	 */
	public interface Config extends PolymorphicConfiguration<ToolAccessStateSource> {
		// No settings.
	}

	/**
	 * Creates a {@link ToolAccessStateSource} from configuration.
	 */
	@CalledByReflection
	public ToolAccessStateSource(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public Registration subscribe(ViewContext context, ChannelSink sink) {
		sink.publish(ToolAccessState.current());
		return Registration.NONE;
	}

}
