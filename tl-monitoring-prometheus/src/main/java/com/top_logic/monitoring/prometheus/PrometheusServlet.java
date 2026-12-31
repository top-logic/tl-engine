/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.monitoring.prometheus;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.basic.Logger;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.util.metrics.MetricsOutput;
import com.top_logic.util.metrics.MetricsService;

/**
 * Delivers the metrics of this cluster node to Prometheus.
 *
 * <p>
 * The request must contain the {@link PrometheusOutput.Config#getToken() token of the application} in the header
 * {@value #AUTHORIZATION}. The access token of a user is not accepted.
 * </p>
 */
public class PrometheusServlet extends HttpServlet {

	/** Format of the response, understood by all versions of Prometheus. */
	static final String CONTENT_TYPE = "text/plain; version=0.0.4; charset=utf-8";

	/** Header with the token. */
	static final String AUTHORIZATION = "Authorization";

	private static final String CHALLENGE = "WWW-Authenticate";

	private static final String BEARER = "Bearer";

	@Override
	protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
		PrometheusOutput output = findOutput();
		SecretSource token = output == null ? null : output.getToken();
		if (token == null || !token.isAvailable()) {
			response.setStatus(HttpServletResponse.SC_NOT_FOUND);
			return;
		}

		boolean accepted;
		try {
			accepted = token.matches(getToken(request));
		} catch (I18NRuntimeException ex) {
			Logger.error("Cannot read the token for Prometheus.", ex, PrometheusServlet.class);
			response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
			return;
		}
		if (!accepted) {
			response.setHeader(CHALLENGE, BEARER);
			response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
			return;
		}

		byte[] values = output.getValues().getBytes(StandardCharsets.UTF_8);
		response.setContentType(CONTENT_TYPE);
		response.setHeader("Cache-Control", "no-store");
		response.setContentLength(values.length);
		response.getOutputStream().write(values);
	}

	private static PrometheusOutput findOutput() {
		if (!MetricsService.Module.INSTANCE.isActive()) {
			return null;
		}
		for (MetricsOutput output : MetricsService.getInstance().getOutputs()) {
			if (output instanceof PrometheusOutput result) {
				return result;
			}
		}
		return null;
	}

	/** The token of the request, <code>null</code> if there is none. */
	private static String getToken(HttpServletRequest request) {
		String header = request.getHeader(AUTHORIZATION);
		int length = BEARER.length();
		if (header == null || !header.regionMatches(true, 0, BEARER + ' ', 0, length + 1)) {
			return null;
		}
		return header.substring(length + 1).trim();
	}

}
