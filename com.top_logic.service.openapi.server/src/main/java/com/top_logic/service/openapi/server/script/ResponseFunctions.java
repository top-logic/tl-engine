/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.script;

import static com.top_logic.model.search.expr.SearchExpression.*;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.model.search.expr.config.operations.Unfiltered;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions creating the response of an operation.
 */
@ScriptPrefix("")
public class ResponseFunctions extends TLScriptFunctions {

	/**
	 * Creates a response object that is returned in response to an HTTP request.
	 *
	 * <p>
	 * If the operation is executed within a transaction, the <code>statusCode</code> determines its
	 * outcome: a successful status (<code>2xx</code>) commits the transaction, any other status
	 * rolls it back. This ensures that no changes are persisted to the database when the response
	 * indicates a failure.
	 * </p>
	 *
	 * <p>
	 * If the content is binary data with a name, the response is sent with the header
	 * <code>Content-Disposition: inline; filename="&lt;name&gt;"</code>, unless the operation sets
	 * this header itself. This does not change how a browser displays the content, but a saved file
	 * carries its name. This also applies to binary data that an operation returns without
	 * <code>response(...)</code>.
	 * </p>
	 *
	 * <p>
	 * <b>Example 1</b>
	 * </p>
	 *
	 * <pre>response(200, {"name": "Rüdiger"});</pre>
	 *
	 * <p>
	 * The request was successful and <code>{"name": "Rüdiger"}</code> is sent with the content type
	 * <code>application/json</code>.
	 * </p>
	 *
	 * <p>
	 * <b>Example 2</b>
	 * </p>
	 *
	 * <pre>response(404);</pre>
	 *
	 * <p>
	 * The standard response is sent that the resource was not found.
	 * </p>
	 *
	 * <p>
	 * <b>Example 3</b>
	 * </p>
	 *
	 * <pre>response(
	 *   500,
	 *   "&lt;html&gt;
	 *     &lt;head&gt;&lt;title&gt;Error 500 Server Error&lt;/title&gt;&lt;/head&gt;
	 *     &lt;body&gt;&lt;h2&gt;HTTP ERROR 500 Server Error&lt;/h2&gt;&lt;/body&gt;
	 *    &lt;/html&gt;",
	 *   "text/html");</pre>
	 *
	 * <p>
	 * The error code <code>500</code> is sent with the given content.
	 * </p>
	 *
	 * <p>
	 * <b>Example 4</b>
	 * </p>
	 *
	 * <pre>response(201, null, null, {"Location": $url});</pre>
	 *
	 * <p>
	 * The request created a resource. The status <code>201</code> is sent with the header
	 * <code>Location</code> and an empty body.
	 * </p>
	 *
	 * <p>
	 * <b>Example 5</b>
	 * </p>
	 *
	 * <pre>response(200, $zip, null, {
	 *   "Content-Disposition": "attachment; filename=\"export.zip\"",
	 *   "Cache-Control": "no-store"
	 * });</pre>
	 *
	 * <p>
	 * The binary data in <code>$zip</code> is sent as download with the file name
	 * <code>export.zip</code> and must not be cached.
	 * </p>
	 *
	 * @param statusCode
	 *        Status code for the response. HTTP response codes are specified here, e.g. 200 (OK) or 404
	 *        (NOT FOUND). Type: Number.
	 * @param content
	 *        Content of the response. If no content is given and the status code is below 400, the response
	 *        is sent with this status, its headers and an empty body. Without content, a status code from
	 *        400 on is interpreted as an error code and the standard response of the container is sent.
	 * @param contentType
	 *        Content type of the response. This must match the result of the response. Type: Character
	 *        string. Default: application/json.
	 * @param headers
	 *        Additional headers of the response. Maps the name of a header to a character string or a list
	 *        of character strings. A list results in a header line for each value. The arguments
	 *        <code>statusCode</code> and <code>contentType</code> take precedence over a header of the same
	 *        name. Type: Dictionary.
	 * @return The response to return from the operation.
	 */
	@Label("Response")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static Response response(@Mandatory Object statusCode, Object content, Object contentType, Object headers) {
		return new Response(asInt(CALL, statusCode), content, asString(contentType), headers(headers));
	}

	private static Map<String, List<String>> headers(Object value) {
		if (value == null) {
			return Collections.emptyMap();
		}
		Map<String, List<String>> result = new LinkedHashMap<>();
		for (Map.Entry<?, ?> entry : asMap(CALL, value).entrySet()) {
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

}
