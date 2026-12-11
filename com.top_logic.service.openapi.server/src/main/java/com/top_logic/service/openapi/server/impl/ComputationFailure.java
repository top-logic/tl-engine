/*
 * SPDX-FileCopyrightText: 2022 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.impl;

import jakarta.servlet.http.HttpServletResponse;

/**
 * {@link Exception} that is thrown when processing the request failed for internal, non-technical
 * failures. This exception is not logged as error; the stack is ignored.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class ComputationFailure extends Exception {

	private final int _status;

	/**
	 * Creates a new {@link ComputationFailure} answered with
	 * {@link HttpServletResponse#SC_INTERNAL_SERVER_ERROR}.
	 * 
	 * @param message
	 *        see {@link Exception#Exception(String)}
	 * @param ex
	 *        The cause of the problem.
	 */
	public ComputationFailure(String message, Throwable ex) {
		this(message, ex, HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
	}

	/**
	 * Creates a new {@link ComputationFailure}.
	 * 
	 * @param message
	 *        see {@link Exception#Exception(String)}. For another status than
	 *        {@link HttpServletResponse#SC_INTERNAL_SERVER_ERROR} the message sent to the client as
	 *        it is, so it must be a message for the user of the API.
	 * @param ex
	 *        The cause of the problem.
	 * @param status
	 *        The HTTP status to answer the request with.
	 */
	public ComputationFailure(String message, Throwable ex, int status) {
		super(message, ex);
		_status = status;
	}

	/**
	 * The HTTP status to answer the failed request with.
	 */
	public int getStatus() {
		return _status;
	}

}
