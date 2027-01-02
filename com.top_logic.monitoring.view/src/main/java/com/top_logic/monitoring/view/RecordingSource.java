/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.monitoring.view;

import java.util.Date;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelSink;
import com.top_logic.layout.view.channel.ChannelSource;
import com.top_logic.util.metrics.MetricsService;

/**
 * {@link ChannelSource} publishing the time of the last recording of the {@link MetricsService} on this
 * cluster node.
 *
 * <p>
 * A script reading metrics takes the channel as input to be evaluated again after each recording.
 * </p>
 */
public class RecordingSource extends AbstractConfiguredInstance<PolymorphicConfiguration<RecordingSource>>
		implements ChannelSource {

	/**
	 * Creates a {@link RecordingSource} from configuration.
	 */
	@CalledByReflection
	public RecordingSource(InstantiationContext context, PolymorphicConfiguration<RecordingSource> config) {
		super(context, config);
	}

	@Override
	public Registration subscribe(ViewContext context, ChannelSink sink) {
		Runnable listener = () -> sink.publish(new Date());
		MetricsService.addRecordingListener(listener);
		listener.run();
		return Registration.onDispose(() -> MetricsService.removeRecordingListener(listener));
	}

}
