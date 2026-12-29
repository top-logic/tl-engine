/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.chatcompletions;

import java.io.IOException;
import java.util.Map;

import com.top_logic.ai.core.provider.ErrorClassifier;
import com.top_logic.ai.core.provider.ProviderException.Kind;

import de.haumacher.msgbuf.io.StringR;
import de.haumacher.msgbuf.json.JsonReader;
import de.haumacher.msgbuf.json.JsonToken;

/**
 * The error a server speaking a protocol of <i>OpenAI</i> answers a refused request with.
 *
 * <p>
 * <i>OpenAI</i> wraps the fields in an object {@code error}, other servers send them at the top level;
 * both are read.
 * </p>
 *
 * @param message
 *        The words of the provider; the whole body if it has no message.
 * @param code
 *        The machine-readable code, empty if there is none.
 * @param type
 *        The type of the error, empty if there is none.
 */
public record OpenAIError(String message, String code, String type) {

	/**
	 * The codes and types that tell what is wrong with the account of the application.
	 *
	 * <p>
	 * They are sent with the status of a rate limit, although no retry helps.
	 * </p>
	 */
	private static final Map<String, Kind> ACCOUNT_KINDS = Map.of(
		"credit_balance_exhausted", Kind.BILLING,
		"organization_spend_limit_exceeded", Kind.USAGE_LIMIT,
		"project_spend_limit_exceeded", Kind.USAGE_LIMIT,
		"api_key_spend_limit_exceeded", Kind.USAGE_LIMIT,
		"organization_usage_limit_exceeded", Kind.USAGE_LIMIT,
		"insufficient_quota", Kind.USAGE_LIMIT);

	/**
	 * Reads the body of an error response.
	 */
	public static OpenAIError parse(String body) {
		String[] fields = { "", "", "" };
		try (JsonReader json = new JsonReader(new StringR(body))) {
			readFields(json, fields);
		} catch (IOException | RuntimeException ex) {
			// No JSON, or cut off: what was read before is used.
		}
		return new OpenAIError(fields[0].isEmpty() ? body : fields[0], fields[1], fields[2]);
	}

	private static void readFields(JsonReader json, String[] fields) throws IOException {
		json.beginObject();
		while (json.hasNext()) {
			String name = json.nextName();
			switch (name) {
				case "error" -> {
					if (json.peek() == JsonToken.BEGIN_OBJECT) {
						readFields(json, fields);
					} else {
						json.skipValue();
					}
				}
				case "message" -> fields[0] = text(json);
				case "code" -> fields[1] = text(json);
				case "type" -> fields[2] = text(json);
				default -> json.skipValue();
			}
		}
		json.endObject();
	}

	private static String text(JsonReader json) throws IOException {
		return switch (json.peek()) {
			case STRING, NUMBER -> json.nextString();
			default -> {
				json.skipValue();
				yield "";
			}
		};
	}

	/**
	 * What is wrong with the account of the application, <code>null</code> if the error is about
	 * something else.
	 */
	public Kind accountKind() {
		Kind byCode = ACCOUNT_KINDS.get(code());
		return byCode != null ? byCode : ACCOUNT_KINDS.get(type());
	}

	/**
	 * Classifies this error: by the state of the {@link #accountKind() account}, then by the given
	 * table, then by the status.
	 *
	 * @param statusCode
	 *        The HTTP status of the response.
	 * @param kinds
	 *        The {@link Kind} of further codes and types the provider sends.
	 */
	public Kind kind(int statusCode, Map<String, Kind> kinds) {
		Kind account = accountKind();
		if (account != null) {
			return account;
		}
		return ErrorClassifier.classify(kinds.containsKey(code()) ? code() : type(), statusCode, kinds);
	}
}
