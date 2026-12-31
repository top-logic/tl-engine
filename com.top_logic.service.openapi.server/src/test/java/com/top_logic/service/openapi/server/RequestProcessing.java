/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server;

import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.service.openapi.server.authentication.Authenticator;
import com.top_logic.service.openapi.server.impl.ServiceMethod;

/**
 * Access to the processing of a request by the {@link OpenApiServer} for tests in other packages.
 */
public class RequestProcessing {

	/**
	 * Processes the request like an operation without parameters.
	 */
	public static void process(ServiceMethod implementation, Authenticator authenticator, HttpServletRequest request,
			HttpServletResponse response) throws Exception {
		new PathHandler("/test", List.of(), implementation, authenticator).handleRequest(request, response, Map.of());
	}

}
