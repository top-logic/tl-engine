/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.servlet;

import jakarta.servlet.http.HttpServletResponse;

/**
 * The {@code Content-Disposition} header of a file sent to the browser (RFC 6266).
 *
 * <p>
 * The file name is given twice: as {@code filename*} in UTF-8 (RFC 5987), so that a name with
 * characters beyond ASCII arrives intact, and as a plain {@code filename} with such characters
 * replaced, for a client that does not read the former.
 * </p>
 */
public class ContentDisposition {

	/** Name of the header. */
	public static final String HEADER = com.top_logic.basic.io.binary.ContentDisposition.HEADER;

	/**
	 * Marks the response as a file to save under the given name, rather than to display.
	 */
	public static void setAttachment(HttpServletResponse response, String name) {
		response.setHeader(HEADER, attachment(name));
	}

	/**
	 * Marks the response as a file to display in the browser, saved under the given name.
	 */
	public static void setInline(HttpServletResponse response, String name) {
		response.setHeader(HEADER, inline(name));
	}

	/**
	 * The header value of an attachment of the given name.
	 */
	public static String attachment(String name) {
		return com.top_logic.basic.io.binary.ContentDisposition.headerValue(true, name);
	}

	/**
	 * The header value of an inline file of the given name.
	 */
	public static String inline(String name) {
		return com.top_logic.basic.io.binary.ContentDisposition.headerValue(false, name);
	}

}
