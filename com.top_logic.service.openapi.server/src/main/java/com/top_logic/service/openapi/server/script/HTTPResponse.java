/*
 * SPDX-FileCopyrightText: 2022 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.script;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.EvalContext;
import com.top_logic.model.search.expr.GenericMethod;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.operations.AbstractSimpleMethodBuilder;
import com.top_logic.model.search.expr.config.operations.ArgumentDescriptor;
import com.top_logic.util.error.TopLogicException;

/**
 * Creates an HTTP response object to deliver to an {@link HttpServletResponse}.
 *
 * <p>
 * Supports textual payloads (JSON, plain text, XML, ...) as well as binary payloads. Pass a
 * {@link com.top_logic.basic.io.binary.BinaryData}, a {@code byte[]}, or an
 * {@link java.io.InputStream} as the {@code content} argument to stream raw bytes.
 * </p>
 *
 * <p>
 * The {@code contentType} argument is optional. When omitted, a sensible default is derived
 * from the {@code content}: a {@link com.top_logic.basic.io.binary.BinaryData}'s own content
 * type takes precedence; raw {@code byte[]} and {@link java.io.InputStream} default to
 * {@code application/octet-stream}; collections and maps default to {@code application/json};
 * everything else defaults to {@code text/plain}.
 * </p>
 *
 * <p>
 * The optional {@code headers} argument maps names of response headers to a text or a list of
 * texts. A list results in a header line for each of its values.
 * </p>
 *
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class HTTPResponse extends GenericMethod {

	/**
	 * Creates a new {@link HTTPResponse}.
	 */
	protected HTTPResponse(String name, SearchExpression[] arguments) {
		super(name, arguments);
	}

	@Override
	public GenericMethod copy(SearchExpression[] arguments) {
		return new HTTPResponse(getName(), arguments);
	}

	@Override
	public TLType getType(List<TLType> argumentTypes) {
		return null;
	}

	@Override
	protected Object eval(Object[] arguments, EvalContext definitions) {
		int sc = asInt(arguments[0]);
		Object result = arguments[1];
		String contentType = asString(arguments[2]);
		Map<String, List<String>> headers = headers(arguments[3]);
		return new Response(sc, result, contentType, headers);
	}

	private Map<String, List<String>> headers(Object value) {
		if (value == null) {
			return Collections.emptyMap();
		}
		Map<String, List<String>> result = new LinkedHashMap<>();
		for (Map.Entry<?, ?> entry : asMap(value).entrySet()) {
			String name = asString(entry.getKey());
			result.put(name, headerValues(name, entry.getValue()));
		}
		return result;
	}

	private static List<String> headerValues(String name, Object value) {
		if (value instanceof String text) {
			return List.of(text);
		}
		if (value instanceof Collection<?> collection) {
			List<String> result = new ArrayList<>(collection.size());
			for (Object element : collection) {
				if (!(element instanceof String text)) {
					throw invalidHeaderValue(name, value);
				}
				result.add(text);
			}
			return Collections.unmodifiableList(result);
		}
		throw invalidHeaderValue(name, value);
	}

	private static TopLogicException invalidHeaderValue(String name, Object value) {
		return new TopLogicException(I18NConstants.ERROR_INVALID_HEADER_VALUE__NAME_VALUE.fill(name, value));
	}

	/**
	 * {@link AbstractSimpleMethodBuilder} creating {@link HTTPResponse}.
	 */
	public static final class Builder extends AbstractSimpleMethodBuilder<HTTPResponse> {

		/** Name of the argument with the status code of the response. */
		public static final String STATUS_CODE = "statusCode";

		/** Name of the argument with the body of the response. */
		public static final String CONTENT = "content";

		/** Name of the argument with the content type of the response. */
		public static final String CONTENT_TYPE = "contentType";

		/**
		 * Name of the argument mapping names of response headers to a text or a list of texts.
		 */
		public static final String HEADERS = "headers";

		/** Description of parameters for a {@link HTTPResponse}. */
		public static final ArgumentDescriptor DESCRIPTOR = ArgumentDescriptor.builder()
			.mandatory(STATUS_CODE)
			.optional(CONTENT)
			.optional(CONTENT_TYPE)
			.optional(HEADERS)
			.build();

		/**
		 * Creates a {@link Builder}.
		 */
		public Builder(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		@Override
		public HTTPResponse build(Expr expr, SearchExpression[] args)
				throws ConfigurationException {
			return new HTTPResponse(getConfig().getName(), args);
		}

		@Override
		public ArgumentDescriptor descriptor() {
			return DESCRIPTOR;
		}

	}

}

