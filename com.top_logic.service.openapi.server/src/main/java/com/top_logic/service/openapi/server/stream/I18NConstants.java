/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.stream;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en The type "{0}" has no objects that can be observed.
	 */
	public static ResKey1 ERROR_NO_OBJECT_TYPE__TYPE;

	/**
	 * @en Events need objects with history, but objects of the type "{0}" are stored without history
	 *     in the tables {1}.
	 */
	public static ResKey2 ERROR_NO_HISTORY__TYPE_TABLES;

	/**
	 * @en The event stream "{0}" must be able to deliver missed events for at least one minute.
	 */
	public static ResKey1 ERROR_REPLAY_DURATION_TOO_SHORT__PATH;

	/** @en The property "{0}" is not valid JSON: {1} */
	public static ResKey2 ERROR_NOT_JSON__PROPERTY_PROBLEM;

	/**
	 * @en The event name "{1}" in the event stream "{0}" is invalid. It must be unique in the stream,
	 *     different from "reset", at most 100 characters long and without control characters.
	 */
	public static ResKey2 ERROR_INVALID_EVENT_NAME__PATH_NAME;

	/**
	 * @en The event "{1}" in the event stream "{0}" is configured incorrectly.
	 */
	public static ResKey2 ERROR_INVALID_EVENT_SOURCE__PATH_NAME;

	/**
	 * @en The server has reached its maximum number of event streams. Try again later.
	 */
	public static ResKey ERROR_TOO_MANY_STREAMS;

	/**
	 * @en This account has reached its maximum number of event streams. Close another one first.
	 */
	public static ResKey ERROR_TOO_MANY_STREAMS_OF_ACCOUNT;

	static {
		initConstants(I18NConstants.class);
	}
}
