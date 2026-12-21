/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.client.registry.impl.call.request;

import java.nio.charset.Charset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.hc.core5.http.ClassicHttpRequest;
import org.apache.hc.core5.http.Header;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.io.entity.StringEntity;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.json.JsonUtilities;
import com.top_logic.basic.json.JSON;
import com.top_logic.service.openapi.client.registry.impl.call.Call;
import com.top_logic.service.openapi.client.registry.impl.call.CallArguments;
import com.top_logic.service.openapi.client.registry.impl.call.CallBuilder;
import com.top_logic.service.openapi.client.registry.impl.call.CallBuilderFactory;
import com.top_logic.service.openapi.client.registry.impl.call.CallFunction;
import com.top_logic.service.openapi.client.registry.impl.call.MethodSpec;

/**
 * Produces a {@link CallBuilder} constructing a request body in JSON format.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class JSONRequestBody extends AbstractConfiguredInstance<JSONRequestBody.Config<?>> implements CallBuilderFactory {

	/**
	 * Configuration options for {@link JSONRequestBody}.
	 */
	@TagName("json-body")
	public interface Config<I extends JSONRequestBody> extends CallBuilderFactory.Config<I> {

		/** Configuration name of {@link #getJson()}. */
		String JSON = "json";

		/**
		 * Function constructing a JSON value.
		 * 
		 * <p>
		 * A TL-Script is an expression that has access to all parameter values, which are
		 * implicitly defined as TL-Script variables.
		 * </p>
		 * 
		 * <p>
		 * If no function is given, a JSON object is constructed that contains a property for each
		 * function parameter. Each property gets the value assigned that is passed as argument to
		 * the TL-Script function for the corresponding parameter.
		 * </p>
		 */
		@Name(JSON)
		PolymorphicConfiguration<? extends CallFunction> getJson();

		/**
		 * Setter for {@link #getJson()}.
		 */
		void setJson(PolymorphicConfiguration<? extends CallFunction> value);
	}

	private final CallFunction _json;

	/**
	 * Creates a {@link JSONRequestBody} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public JSONRequestBody(InstantiationContext context, Config<?> config) {
		super(context, config);
		_json = context.getInstance(config.getJson());
	}

	@Override
	public CallBuilder createRequestModifier(MethodSpec method) {
		List<String> parameters = method.getParameterNames();

		CallFunction json = _json;
		if (json == null) {
			return new JsonBodyBuilder() {
				@Override
				protected String jsonBody(ClassicHttpRequest request, Call call) {
					Map<String, Object> value = new HashMap<>();
					for (int n = 0, cnt = parameters.size(); n < cnt; n++) {
						value.put(parameters.get(n), call.getArgument(n));
					}
					return JSON.toString(value);
				}
			};
		} else {
			return new JsonBodyBuilder() {
				@Override
				protected String jsonBody(ClassicHttpRequest request, Call call) {
					// A call of an OpenAPI client method is performed during the evaluation of the calling
					// script (see RPCMethod), so this value is an intermediate result of that script, see
					// CallFunction.
					Object value = json.compute(CallArguments.of(method, call));
					return JSON.toString(value);
				}
			};
		}
	}

	private abstract static class JsonBodyBuilder implements CallBuilder {

		private static final String CONTENT_TYPE_HEADER = "content-type";

		@Override
		public void buildRequest(ClassicHttpRequest request, Call call) {
			HttpEntity body =
				new StringEntity(jsonBody(request, call), Charset.forName(JsonUtilities.DEFAULT_JSON_ENCODING));
			request.setEntity(body);
			ensureContentType(request);
		}

		private void ensureContentType(ClassicHttpRequest request) {
			/* Ensure that content type is set if not yet present. If a later CallBuilder wants to
			 * set the "content-type" header, our setting will be overridden. */
			Header[] headers = request.getHeaders(CONTENT_TYPE_HEADER);
			if (headers == null || headers.length == 0) {
				request.setHeader(CONTENT_TYPE_HEADER, JsonUtilities.JSON_CONTENT_TYPE_HEADER);
			}
		}

		/**
		 * Creates the actual body string.
		 */
		protected abstract String jsonBody(ClassicHttpRequest request, Call call);

	}
}
