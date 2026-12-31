/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.authentication;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Marks a request whose credential was accepted, and is checked again while the request is being
 * processed.
 *
 * <p>
 * An operation that takes long repeats the check regularly, since the credential may be revoked
 * meanwhile. An {@link Authenticator} that records the use of a credential does not do so for a
 * {@link #isRepeated(HttpServletRequest) repeated} check: it is no new use, and an operation without
 * any activity would write to the database again and again.
 * </p>
 */
public final class RepeatedCheck {

	/**
	 * Name of the request attribute marking the request.
	 */
	public static final String ATTRIBUTE = RepeatedCheck.class.getName();

	private RepeatedCheck() {
		// Static utility.
	}

	/**
	 * Marks all following checks of the credential of the request as repeated ones.
	 */
	public static void mark(HttpServletRequest req) {
		req.setAttribute(ATTRIBUTE, Boolean.TRUE);
	}

	/**
	 * Whether the credential of the request was accepted before.
	 */
	public static boolean isRepeated(HttpServletRequest req) {
		return req.getAttribute(ATTRIBUTE) != null;
	}

}
