/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import com.google.common.net.UrlEscapers;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.layout.URLPathBuilder;
import com.top_logic.layout.URLPathParser;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions encoding texts for use in a URL and decoding them again.
 *
 * <p>
 * A URL assembled from names of objects is only valid, if each name is encoded for the part of the
 * URL it is placed in: a segment of the path, or the name or value of a query parameter.
 * </p>
 */
@ScriptPrefix("url")
public class UrlFunctions extends TLScriptFunctions {

	/**
	 * Encodes a text as one segment of a URL path.
	 *
	 * <p>
	 * All characters not allowed in a path segment are encoded, also <code>/</code> and
	 * <code>;</code>, so that the result is always exactly one segment. Letters, digits and the
	 * characters <code>-._~</code> remain unchanged. Non-ASCII characters are encoded as UTF-8.
	 * </p>
	 *
	 * <p>
	 * Example: <code>urlEncodePathSegment("Über uns/s t?y.css")</code> results in
	 * <code>%C3%9Cber%20uns%2Fs%20t%3Fy.css</code>.
	 * </p>
	 *
	 * @param text
	 *        The text to encode.
	 * @return The encoded path segment, or <code>null</code> if no text is given.
	 */
	@Label("URL-encode a path segment")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String encodePathSegment(@Mandatory String text) {
		if (text == null) {
			return null;
		}
		return URLPathBuilder.escapeUrlPathSegment(text);
	}

	/**
	 * Decodes a segment of a URL path.
	 *
	 * <p>
	 * Each <code>%XX</code> sequence is replaced by the character it encodes, read as UTF-8. A
	 * <code>+</code> remains unchanged. A text that is not correctly encoded, for example with a
	 * <code>%</code> that is not followed by two hexadecimal digits, or whose bytes are not valid
	 * UTF-8, is an error.
	 * </p>
	 *
	 * <p>
	 * Example: <code>urlDecodePathSegment("%C3%9Cber%20uns%2Fs%20t%3Fy.css")</code> results in
	 * <code>Über uns/s t?y.css</code>.
	 * </p>
	 *
	 * @param text
	 *        The encoded path segment.
	 * @return The decoded text, or <code>null</code> if no text is given.
	 */
	@Label("URL-decode a path segment")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String decodePathSegment(@Mandatory String text) {
		if (text == null) {
			return null;
		}
		try {
			return URLPathParser.decodeUrlPathSegment(text);
		} catch (IllegalArgumentException ex) {
			throw invalidEncoding(text, ex);
		}
	}

	/**
	 * Encodes a text as name or value of a query parameter of a URL.
	 *
	 * <p>
	 * The text is encoded as in an HTML form: a space becomes <code>+</code>, the characters
	 * <code>&amp;</code>, <code>=</code>, <code>+</code> and all other characters not allowed in a
	 * query parameter are encoded. Letters, digits and the characters <code>-._*</code> remain
	 * unchanged. Non-ASCII characters are encoded as UTF-8.
	 * </p>
	 *
	 * <p>
	 * Example: <code>urlEncodeQueryParameter("a b&amp;c=d")</code> results in
	 * <code>a+b%26c%3Dd</code>.
	 * </p>
	 *
	 * @param text
	 *        The text to encode.
	 * @return The encoded query parameter name or value, or <code>null</code> if no text is given.
	 */
	@Label("URL-encode a query parameter")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String encodeQueryParameter(@Mandatory String text) {
		if (text == null) {
			return null;
		}
		return UrlEscapers.urlFormParameterEscaper().escape(text);
	}

	/**
	 * Decodes the name or value of a query parameter of a URL.
	 *
	 * <p>
	 * Each <code>%XX</code> sequence is replaced by the character it encodes, read as UTF-8, and
	 * each <code>+</code> by a space. A text that is not correctly encoded, for example with a
	 * <code>%</code> that is not followed by two hexadecimal digits, or whose bytes are not valid
	 * UTF-8, is an error.
	 * </p>
	 *
	 * <p>
	 * Example: <code>urlDecodeQueryParameter("a+b%26c%3Dd")</code> results in
	 * <code>a b&amp;c=d</code>.
	 * </p>
	 *
	 * @param text
	 *        The encoded query parameter name or value.
	 * @return The decoded text, or <code>null</code> if no text is given.
	 */
	@Label("URL-decode a query parameter")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	public static String decodeQueryParameter(@Mandatory String text) {
		if (text == null) {
			return null;
		}
		try {
			return URLPathParser.decodeUrlEncoding(text, true);
		} catch (IllegalArgumentException ex) {
			throw invalidEncoding(text, ex);
		}
	}

	private static TopLogicException invalidEncoding(String text, IllegalArgumentException cause) {
		return new TopLogicException(I18NConstants.ERROR_INVALID_URL_ENCODING__TEXT.fill(text), cause);
	}

}
