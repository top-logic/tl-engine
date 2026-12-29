/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.basic.util.ResKey3;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en The issue tracker {0} has no "{1}", or it has no issues.
	 */
	public static ResKey2 ERROR_NO_PLACE__TRACKER_PLACE;

	/**
	 * @en "{0}" has no issue {1}.
	 */
	public static ResKey2 ERROR_ISSUE_NOT_FOUND__PLACE_NUMBER;

	/**
	 * @en There is no label {0}. The labels are: {1}.
	 */
	public static ResKey2 ERROR_UNKNOWN_LABELS__LABELS_KNOWN;

	/**
	 * @en The credentials for the issue tracker {0} are not available.
	 */
	public static ResKey1 ERROR_CREDENTIALS_UNAVAILABLE__TRACKER;

	/**
	 * @en The issue tracker {0} rejects the credentials.
	 */
	public static ResKey1 ERROR_AUTHENTICATION_FAILED__TRACKER;

	/**
	 * @en The credentials do not permit this for the issues of "{1}" in {0}: {2}
	 */
	public static ResKey3 ERROR_PERMISSION_DENIED__TRACKER_PLACE_PROBLEM;

	/**
	 * @en The issue tracker {0} cannot be reached: {1}
	 */
	public static ResKey2 ERROR_TRACKER_UNREACHABLE__TRACKER_PROBLEM;

	/**
	 * @en The issue tracker {0} failed: {1}
	 */
	public static ResKey2 ERROR_TRACKER_FAILED__TRACKER_PROBLEM;

	/**
	 * @en The issue tracker of "{0}" does not accept attachments.
	 */
	public static ResKey1 ERROR_ATTACHMENTS_NOT_SUPPORTED__PLACE;

	/**
	 * @en The file "{1}" is larger than the issue tracker of "{0}" accepts.
	 */
	public static ResKey2 ERROR_ATTACHMENT_TOO_LARGE__PLACE_FILE;

	/**
	 * @en The credentials do not permit attaching the file "{1}" to an issue of "{0}".
	 */
	public static ResKey2 ERROR_ATTACHMENT_PERMISSION_DENIED__PLACE_FILE;

	/**
	 * @en The issue tracker of "{0}" does not accept the file "{1}": {2}
	 */
	public static ResKey3 ERROR_ATTACHMENT_REFUSED__PLACE_FILE_PROBLEM;

	/**
	 * @en "{0}" is not a known type of issue tracker. The known types are: {1}.
	 */
	public static ResKey2 ERROR_UNKNOWN_PROVIDER_TYPE__TYPE_KNOWN;

	/**
	 * @en The issue tracker "{1}" has no "{0}". It has: {2}
	 */
	public static ResKey3 ERROR_UNKNOWN_PLACE__PLACE_TRACKER_PLACES;

	/**
	 * @en The connection to the issue tracker needs the URL of its server.
	 */
	public static ResKey ERROR_MISSING_URL;

	/**
	 * @en The URL of the issue tracker is not valid. Enter the HTTP or HTTPS address of the server
	 *     without parameters, e.g. https://tracker.example.com/.
	 */
	public static ResKey ERROR_INVALID_URL;

	/**
	 * @en The URL of the issue tracker must not contain a user name or password. Enter them
	 *     separately.
	 */
	public static ResKey ERROR_CREDENTIALS_IN_URL;

	/**
	 * @en The connection to the issue tracker needs a user name.
	 */
	public static ResKey ERROR_MISSING_USER;

	/**
	 * @en The user name must not contain a colon.
	 */
	public static ResKey ERROR_INVALID_USER;

	/**
	 * @en The host name is unknown.
	 */
	public static ResKey REASON_UNKNOWN_HOST;

	/**
	 * @en No connection to this address can be established.
	 */
	public static ResKey REASON_CONNECTION_REFUSED;

	/**
	 * @en There was no answer in time.
	 */
	public static ResKey REASON_TIMEOUT;

	/**
	 * @en The secure connection (TLS) could not be established.
	 */
	public static ResKey REASON_NO_SECURE_CONNECTION;

	/**
	 * @en The secure connection (TLS) could not be established: {0}
	 */
	public static ResKey1 REASON_NO_SECURE_CONNECTION__DETAIL;

	static {
		initConstants(I18NConstants.class);
	}
}
