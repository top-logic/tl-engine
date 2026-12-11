/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.impl;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import jakarta.activation.MimeType;
import jakarta.activation.MimeTypeParseException;
import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.annotation.FrameworkInternal;
import com.top_logic.basic.config.json.JsonUtilities;
import com.top_logic.basic.io.BinaryContent;
import com.top_logic.basic.io.Content;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ComputationEx2;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.servlet.ContentDisposition;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.ScriptAbort;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.service.openapi.server.script.Response;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link ServiceMethod} executing a TL-Script expression.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class ServiceMethodByExpression implements ServiceMethod {

	private final String _path;

	private final List<String> _parameters;

	private final boolean _transaction;

	private final QueryExecutor _operation;

	/**
	 * Creates a {@link ServiceMethodByExpression}.
	 * 
	 * @param path
	 *        The path, this {@link ServiceMethod} is registered on.
	 * @param parameters
	 *        The list of parameter names to take values from
	 *        {@link #handleRequest(Person, Map, HttpServletResponse) arguments map}. The argument value are
	 *        passed to the script function in the given order.
	 * @param transaction
	 *        Whether to execute the given script in a transaction context.
	 * @param operation
	 *        The script to execute. The result of the operation is sent as response in JSON format.
	 */
	public ServiceMethodByExpression(String path, List<String> parameters, boolean transaction, QueryExecutor operation) {
		_path = path;
		_parameters = parameters;
		_transaction = transaction;
		_operation = operation;
	}

	/**
	 * The script executed upon request.
	 *
	 * <p>
	 * Exposed for direct unit testing; not intended to be called by application code.
	 * </p>
	 */
	@FrameworkInternal
	public final QueryExecutor getOperation() {
		return _operation;
	}

	@Override
	public void handleRequest(Person account, Map<String, Object> arguments, HttpServletResponse resp)
			throws IOException, ComputationFailure {
		ComputationEx2<Void, ComputationFailure, IOException> job = () -> {
			writeResponse(inInteraction(arguments), resp);
			return null;
		};
		if (account == null) {
			ThreadContext.inSystemContext(ServiceMethodBuilderByExpression.class, job);
		} else {
			TLContextManager.inPersonContext(account, job);
		}
	}

	/**
	 * Writes the given script result to the HTTP response.
	 *
	 * <p>
	 * The {@link Response#getHeaders() headers} are written first, so that status and content type
	 * take precedence over a header of the same name. A response without content and a status below
	 * 400 is sent with an empty body, otherwise as error. Binary content with a name is sent with a
	 * {@link ContentDisposition#HEADER} naming the file, unless the response sets the header itself.
	 * </p>
	 *
	 * <p>
	 * Exposed for direct unit testing; not intended to be called by application code.
	 * </p>
	 */
	@FrameworkInternal
	public final void writeResponse(Response result, HttpServletResponse resp) throws IOException {
		int status = result.getStatus();
		Object body = result.getResult();
		Map<String, List<String>> headers = result.getHeaders();
		writeHeaders(headers, resp);
		if (body == null) {
			if (status < HttpServletResponse.SC_BAD_REQUEST) {
				resp.setStatus(status);
			} else {
				resp.sendError(status);
			}
			return;
		}
		String contentType = result.getContentType();

		if (contentType == null || contentType.isEmpty()) {
			contentType = defaultContentType(body);
		}

		resp.setStatus(status);

		if (body instanceof BinaryDataSource source && !hasHeader(headers, ContentDisposition.HEADER)) {
			String name = source.getName();
			if (!StringServices.isEmpty(name) && !Content.NO_NAME.equals(name)) {
				resp.setHeader(ContentDisposition.HEADER, ContentDisposition.inline(name));
			}
		}

		if (isBinary(body)) {
			writeBinary(body, contentType, resp);
		} else {
			writeText(body, contentType, resp);
		}
	}

	private static void writeHeaders(Map<String, List<String>> headers, HttpServletResponse resp) {
		for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
			String name = entry.getKey();
			boolean first = true;
			for (String value : entry.getValue()) {
				if (first) {
					resp.setHeader(name, value);
					first = false;
				} else {
					resp.addHeader(name, value);
				}
			}
		}
	}

	private static boolean hasHeader(Map<String, List<String>> headers, String name) {
		for (String header : headers.keySet()) {
			if (header.equalsIgnoreCase(name)) {
				return true;
			}
		}
		return false;
	}

	private static void writeText(Object body, String contentType, HttpServletResponse resp) throws IOException {
		String baseType;
		String charset;
		try {
			MimeType mimeType = new MimeType(contentType);
			baseType = mimeType.getBaseType();
			charset = mimeType.getParameter("charset");
		} catch (MimeTypeParseException ex) {
			throw new TopLogicException(I18NConstants.ERROR_INVALID_CONTENT_TYPE__VALUE_MSG
				.fill(contentType, ExceptionUtil.reasonKey(ex)), ex);
		}
		if (charset == null) {
			charset = "utf-8";
		}
		resp.setContentType(baseType);
		resp.setCharacterEncoding(charset);
		String content;
		if (JsonUtilities.JSON_CONTENT_TYPE.equals(baseType)) {
			content = JSON.toString(body);
		} else {
			content = String.valueOf(body);
		}
		resp.getWriter().write(content);
	}

	private static boolean isBinary(Object value) {
		return value instanceof BinaryDataSource || value instanceof BinaryContent || value instanceof byte[]
			|| value instanceof InputStream;
	}

	private static void writeBinary(Object value, String contentType, HttpServletResponse resp) throws IOException {
		resp.setContentType(contentType);
		OutputStream out = resp.getOutputStream();
		if (value instanceof BinaryDataSource source) {
			source.deliverTo(out);
		} else if (value instanceof BinaryContent content) {
			try (InputStream in = content.getStream()) {
				StreamUtilities.copyStreamContents(in, out);
			}
		} else if (value instanceof byte[]) {
			out.write((byte[]) value);
		} else if (value instanceof InputStream) {
			try (InputStream in = (InputStream) value) {
				StreamUtilities.copyStreamContents(in, out);
			}
		} else {
			throw new IllegalStateException("Not a binary value: " + value.getClass().getName());
		}
	}

	private static String defaultContentType(Object value) {
		if (value instanceof BinaryDataSource data) {
			String contentType = data.getContentType();
			if (contentType == null || contentType.isEmpty()) {
				return BinaryDataSource.CONTENT_TYPE_OCTET_STREAM;
			}
			return contentType;
		}
		if (value instanceof BinaryContent) {
			return BinaryDataSource.CONTENT_TYPE_OCTET_STREAM;
		}
		if (value instanceof byte[] || value instanceof InputStream) {
			return BinaryDataSource.CONTENT_TYPE_OCTET_STREAM;
		}
		if (value instanceof Map || value instanceof Collection) {
			return JsonUtilities.JSON_CONTENT_TYPE;
		}
		return "text/plain";
	}

	private Response inInteraction(Map<String, Object> arguments) throws ComputationFailure {
		if (Logger.isDebugEnabled(ServiceMethodByExpression.class)) {
			Logger.debug("Processing request for '" + _path + "', arguments=" + arguments,
				ServiceMethodByExpression.class);
		}
		if (_transaction) {
			try (Transaction tx =
				PersistencyLayer.getKnowledgeBase().beginTransaction(I18NConstants.REST_CALL__NAME.fill(_path))) {
				Response result = createResponse(arguments);
				if (result.isSuccess()) {
					tx.commit();
				} else {
					tx.rollback(I18NConstants.REST_ERROR_RESPONSE__CODE.fill(result.getStatus()));
				}
				return result;
			}
		} else {
			return createResponse(arguments);
		}
	}

	private Response createResponse(Map<String, Object> arguments) throws ComputationFailure {
		Object result = execute(arguments);
		if (result instanceof Response response) {
			return response;
		}
		if (result == null) {
			result = StringServices.EMPTY_STRING;
		}
		return new Response(HttpServletResponse.SC_OK, result, null);
	}

	private Object execute(Map<String, Object> arguments) throws ComputationFailure {
		try {
			return _operation.execute(arguments(arguments));
		} catch (ScriptAbort ex) {
			Object value = ex.getValue();
			if (value instanceof Response resp) {
				// Allow throwing a response to abort a script without failure.
				return resp;
			}
			throw new ComputationFailure(ex.getMessage(), ex);
		} catch (ReadDenied ex) {
			// The script reads a value the calling user must not read: the request is forbidden, and
			// the caller is told why in the language of the user the request is processed for.
			throw new ComputationFailure(Resources.getInstance().getString(ex.getErrorKey()), ex,
				HttpServletResponse.SC_FORBIDDEN);
		} catch (RuntimeException ex) {
			// The message must be built here: Outside the interaction context, the objects referenced
			// by the failure can no longer be accessed.
			throw new ComputationFailure(FailureMessages.scriptFailure(arguments, ex), ex);
		}
	}

	private Object[] arguments(Map<String, Object> arguments) {
		int count = _parameters.size();
		Object[] args = new Object[count];
		for (int n = 0; n < count; n++) {
			args[n] = arguments.get(_parameters.get(n));
		}
		return args;
	}
}