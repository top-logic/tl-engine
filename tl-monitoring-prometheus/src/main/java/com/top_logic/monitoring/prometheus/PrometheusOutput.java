/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.monitoring.prometheus;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.prometheusmetrics.PrometheusConfig;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.credential.SecretSourceFormat;
import com.top_logic.util.metrics.MetricsOutput;

/**
 * {@link MetricsOutput} for the monitoring system Prometheus, which fetches the values from the application.
 *
 * @see PrometheusServlet
 */
@InApp
@Label("Prometheus")
public class PrometheusOutput extends AbstractConfiguredInstance<PrometheusOutput.Config> implements MetricsOutput {

	/**
	 * Configuration options for {@link PrometheusOutput}.
	 */
	public interface Config extends PolymorphicConfiguration<PrometheusOutput> {

		/** @see #getToken() */
		String TOKEN = "token";

		/**
		 * The token Prometheus must present to read the metrics.
		 *
		 * <p>
		 * The metrics are not available as long as the token is not set. A changed token takes effect
		 * immediately.
		 * </p>
		 */
		@Name(TOKEN)
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getToken();

	}

	private final PrometheusMeterRegistry _registry = new PrometheusMeterRegistry(PrometheusConfig.DEFAULT);

	private final SecretSource _token;

	/**
	 * Creates a {@link PrometheusOutput} from configuration.
	 */
	@CalledByReflection
	public PrometheusOutput(InstantiationContext context, Config config) {
		super(context, config);
		_token = context.getInstance(config.getToken());
	}

	@Override
	public MeterRegistry getRegistry() {
		return _registry;
	}

	/**
	 * The token a client must present, <code>null</code> if none is configured.
	 */
	SecretSource getToken() {
		return _token;
	}

	/**
	 * The current values of all metrics in the text format of Prometheus.
	 */
	String getValues() {
		return _registry.scrape(PrometheusServlet.CONTENT_TYPE);
	}

}
