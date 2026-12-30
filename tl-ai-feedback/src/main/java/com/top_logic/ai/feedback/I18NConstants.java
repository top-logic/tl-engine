/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.feedback;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Messages for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en This application has no issue tracker for the reports of its users.
	 * @de Diese Anwendung hat keinen Issue-Tracker für die Meldungen ihrer Benutzer.
	 */
	public static ResKey NO_TRACKER;

	/**
	 * @en The settings of the issue tracker for the reports of the users are incomplete: {0}
	 * @de Die Einstellungen des Issue-Trackers für die Meldungen der Benutzer sind unvollständig: {0}
	 */
	public static ResKey1 ERROR_SETTINGS__REASON;

	/**
	 * @en The place in the issue tracker is missing (tl_feedback_place).
	 * @de Der Ort im Issue-Tracker fehlt (tl_feedback_place).
	 */
	public static ResKey ERROR_MISSING_PLACE;

	/**
	 * @en The access token is missing.
	 * @de Das Zugriffstoken fehlt.
	 */
	public static ResKey ERROR_MISSING_TOKEN;

	/**
	 * @en The access token is missing (secret "{0}").
	 * @de Das Zugriffstoken fehlt (Geheimnis „{0}“).
	 */
	public static ResKey1 ERROR_MISSING_TOKEN__SECRET;

	/**
	 * @en The user name is missing (tl_feedback_user).
	 * @de Der Benutzername fehlt (tl_feedback_user).
	 */
	public static ResKey ERROR_MISSING_USER;

	/**
	 * @en Reported by: {0}
	 * @de Gemeldet von: {0}
	 */
	public static ResKey1 REPORTED_BY__USER;

	/**
	 * What the user is asked to confirm, as heading.
	 *
	 * @en File an issue
	 * @de Issue anlegen
	 */
	public static ResKey CREATE_ISSUE;

	/**
	 * What the user is asked to confirm, as heading.
	 *
	 * @en Write a comment
	 * @de Kommentar schreiben
	 */
	public static ResKey COMMENT_ISSUE;

	/**
	 * @en Create the issue "{0}"
	 * @de Issue „{0}“ anlegen
	 */
	public static ResKey1 CREATE_ISSUE__TITLE;

	/**
	 * @en Write a comment on issue {0}
	 * @de Kommentar zu Issue {0} schreiben
	 */
	public static ResKey1 COMMENT_ISSUE__NUMBER;

	/**
	 * @en Open
	 * @de Offen
	 */
	public static ResKey STATE_OPEN;

	/**
	 * @en Closed
	 * @de Geschlossen
	 */
	public static ResKey STATE_CLOSED;

	/**
	 * @en Sent to
	 * @de Wird gesendet an
	 */
	public static ResKey PREVIEW_TARGET;

	/**
	 * @en Title
	 * @de Titel
	 */
	public static ResKey PREVIEW_TITLE;

	/**
	 * @en Issue
	 * @de Issue
	 */
	public static ResKey PREVIEW_ISSUE;

	/**
	 * @en Text
	 * @de Text
	 */
	public static ResKey PREVIEW_TEXT;

	/**
	 * @en Log of this chat for reading. It contains the whole conversation, also the thinking of the assistant and the results of the tools, which may be confidential.
	 * @de Protokoll dieses Chats zum Lesen. Es enthält das ganze Gespräch, auch die Überlegungen des Assistenten und die Ergebnisse der Tools, die vertraulich sein können.
	 */
	public static ResKey LOG_NOTE_HTML;

	/**
	 * @en Complete log of this chat for evaluation. It contains the whole conversation, also the thinking of the assistant and the results of the tools, which may be confidential.
	 * @de Vollständiges Protokoll dieses Chats zur Auswertung. Es enthält das ganze Gespräch, auch die Überlegungen des Assistenten und die Ergebnisse der Tools, die vertraulich sein können.
	 */
	public static ResKey LOG_NOTE_JSON;

	/**
	 * @en Log of the conversation
	 * @de Protokoll des Gesprächs
	 */
	public static ResKey LOG_TITLE;

	/**
	 * Problem of the settings whose client TLS names secrets that are not provided.
	 *
	 * @en A certificate or key for the TLS connection to the issue tracker is not provided.
	 * @de Ein Zertifikat oder Schlüssel für die TLS-Verbindung zum Issue-Tracker ist nicht hinterlegt.
	 */
	public static ResKey ERROR_MISSING_TLS;

	static {
		initConstants(I18NConstants.class);
	}
}
