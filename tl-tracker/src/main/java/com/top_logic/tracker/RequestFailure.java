/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker;

import java.util.List;
import java.util.Map;

import com.top_logic.basic.ExceptionUtil;

/**
 * A request an issue tracker did not answer with success, or did not answer at all.
 *
 * @see TrackerClient
 */
public class RequestFailure extends Exception {

	/**
	 * The {@link #status()} of a request without a usable answer: the server was not reached, did not
	 * answer in time, or its answer cannot be read.
	 */
	public static final int NO_RESPONSE = 0;

	private final int _status;

	private final String _body;

	private final Map<String, List<String>> _headers;

	/**
	 * Creates a {@link RequestFailure}.
	 *
	 * @param status
	 *        See {@link #status()}.
	 * @param body
	 *        See {@link #body()}.
	 * @param headers
	 *        The headers of the answer, {@code null} for none.
	 * @param cause
	 *        The failure of the client, {@code null} for none.
	 */
	public RequestFailure(int status, String body, Map<String, List<String>> headers, Throwable cause) {
		super(status == NO_RESPONSE && cause != null ? ExceptionUtil.getFullMessage(cause) : "HTTP " + status, cause);
		_status = status;
		_body = body;
		_headers = headers == null ? Map.of() : headers;
	}

	/**
	 * The HTTP status of the answer, or {@link #NO_RESPONSE}.
	 */
	public final int status() {
		return _status;
	}

	/**
	 * The body of the answer, {@code null} for none.
	 */
	public final String body() {
		return _body;
	}

	/**
	 * The first value of the given header of the answer, {@code null} if it has none.
	 */
	public final String header(String name) {
		for (Map.Entry<String, List<String>> entry : _headers.entrySet()) {
			if (name.equalsIgnoreCase(entry.getKey()) && !entry.getValue().isEmpty()) {
				return entry.getValue().get(0);
			}
		}
		return null;
	}

}
