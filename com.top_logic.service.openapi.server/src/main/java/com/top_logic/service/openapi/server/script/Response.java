/*
 * SPDX-FileCopyrightText: 2022 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.script;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletResponse;

/**
 * TL-Script representation of an response to deliver to an {@link ResponseFunctions#response}.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class Response {

	private int _status;

	private String _contentType;

	private Object _result;

	private Map<String, List<String>> _headers;

	/**
	 * Creates a new {@link Response} without {@link #getHeaders() headers}.
	 * 
	 * @param status
	 *        See {@link #getStatus()}.
	 * @param result
	 *        See {@link #getResult()}.
	 * @param contentType
	 *        See {@link #getContentType()}.
	 */
	public Response(int status, Object result, String contentType) {
		this(status, result, contentType, Collections.emptyMap());
	}

	/**
	 * Creates a new {@link Response}.
	 * 
	 * @param status
	 *        See {@link #getStatus()}.
	 * @param result
	 *        See {@link #getResult()}.
	 * @param contentType
	 *        See {@link #getContentType()}.
	 * @param headers
	 *        See {@link #getHeaders()}. Must not be modified afterwards.
	 */
	public Response(int status, Object result, String contentType, Map<String, List<String>> headers) {
		_status = status;
		_contentType = contentType;
		_result = result;
		_headers = Collections.unmodifiableMap(headers);
	}

	/**
	 * Status code for the response.
	 * 
	 * @see HttpServletResponse
	 */
	public int getStatus() {
		return _status;
	}

	/**
	 * Whether this response indicates a successful request.
	 */
	public boolean isSuccess() {
		return getStatus() >= 200 && getStatus() <= 299;
	}

	/**
	 * The actual result to deliver in the HTTP response body.
	 *
	 * <p>
	 * If the value is a {@link com.top_logic.basic.io.binary.BinaryData}, a {@code byte[]},
	 * or a {@link java.io.InputStream}, the raw bytes are streamed to
	 * {@link HttpServletResponse#getOutputStream()}. Otherwise the value is written to
	 * {@link HttpServletResponse#getWriter()} - as JSON when the {@link #getContentType()
	 * content type} is {@code application/json}, or via {@link String#valueOf(Object)}.
	 * </p>
	 *
	 * <p>
	 * When the result is <code>null</code> and the {@link #getStatus() status} is below 400, the
	 * response is sent with its status, its {@link #getHeaders() headers} and an empty body.
	 * Otherwise, the response is treated as error and the container's default page for the error
	 * with code {@link #getStatus()} is delivered.
	 * </p>
	 */
	public Object getResult() {
		return _result;
	}

	/**
	 * Content type of {@link #getResult()}, or <code>null</code> to derive a sensible default
	 * from the result value.
	 *
	 * <p>
	 * When <code>null</code> (or empty) the type is chosen based on the runtime type of
	 * {@link #getResult()}: a {@link com.top_logic.basic.io.binary.BinaryData}'s own
	 * content type takes precedence; raw {@code byte[]} and {@link java.io.InputStream}
	 * default to {@code application/octet-stream}; collections and maps default to
	 * {@code application/json}; everything else defaults to {@code text/plain}.
	 * </p>
	 */
	public String getContentType() {
		return _contentType;
	}

	/**
	 * Additional headers of the response, indexed by the header name in the order given.
	 *
	 * <p>
	 * Each value of the list results in a header line of its own. {@link #getStatus() Status} and
	 * {@link #getContentType() content type} take precedence over a header of the same name.
	 * </p>
	 */
	public Map<String, List<String>> getHeaders() {
		return _headers;
	}

}
