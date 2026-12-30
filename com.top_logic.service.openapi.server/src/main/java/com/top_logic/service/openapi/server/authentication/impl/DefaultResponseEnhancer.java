/*
 * SPDX-FileCopyrightText: 2022 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.authentication.impl;

import java.io.IOException;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.basic.Logger;
import com.top_logic.service.openapi.server.authentication.AuthenticationFailure;
import com.top_logic.service.openapi.server.authentication.ResponseEnhancer;

/**
 * Default implementation of {@link ResponseEnhancer} sending an
 * {@link HttpServletResponse#SC_UNAUTHORIZED unauthorized} error.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class DefaultResponseEnhancer implements ResponseEnhancer {

	/** Control characters, and the line and paragraph separators of Unicode. */
	private static final Pattern LINE_BREAKS = Pattern.compile("[\\p{Cc}\\x{2028}\\x{2029}]+");

	@Override
	public void enhanceResponse(HttpServletResponse response, AuthenticationFailure ex, String requestedPath)
			throws IOException {
		String message = message(ex, requestedPath);
		Throwable cause = ex.getCause();
		if (cause == null) {
			Logger.info(message, DefaultResponseEnhancer.class);
		} else {
			Logger.info(message, cause, DefaultResponseEnhancer.class);
		}

		response.sendError(HttpServletResponse.SC_UNAUTHORIZED, message);
	}

	/**
	 * The text telling that access to the given path was refused.
	 *
	 * <p>
	 * It is a single line: the message of the failure may quote the answer of another server, whose
	 * line breaks must not forge a log entry.
	 * </p>
	 */
	static String message(AuthenticationFailure ex, String requestedPath) {
		String message = "Authentication failure for '" + requestedPath + "': " + ex.getMessage();
		return LINE_BREAKS.matcher(message).replaceAll(" ");
	}

}

