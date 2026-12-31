/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mail;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Messages for this package.
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en Mailbox
	 * @de Postfach
	 */
	public static ResKey SERVICE_KIND;

	/**
	 * @en This application has no mail provider whose mailboxes its agents can use.
	 * @de Diese Anwendung hat keinen E-Mail-Anbieter, dessen Postfächer ihre Agenten benutzen können.
	 */
	public static ResKey NO_PROVIDER;

	/**
	 * @en Send mail
	 * @de E-Mail senden
	 */
	public static ResKey SEND_MAIL;

	/**
	 * @en Send draft
	 * @de Entwurf senden
	 */
	public static ResKey SEND_DRAFT;

	/**
	 * @en Write a draft
	 * @de Entwurf anlegen
	 */
	public static ResKey CREATE_DRAFT;

	/**
	 * @en Move mails
	 * @de E-Mails verschieben
	 */
	public static ResKey MOVE_MAILS;

	/**
	 * @en Mark mails
	 * @de E-Mails markieren
	 */
	public static ResKey FLAG_MAILS;

	/**
	 * @en From
	 * @de Von
	 */
	public static ResKey PREVIEW_FROM;

	/**
	 * @en To
	 * @de An
	 */
	public static ResKey PREVIEW_TO;

	/**
	 * @en Copy to (Cc)
	 * @de Kopie an (Cc)
	 */
	public static ResKey PREVIEW_CC;

	/**
	 * @en Hidden copy to (Bcc)
	 * @de Blindkopie an (Bcc)
	 */
	public static ResKey PREVIEW_BCC;

	/**
	 * @en Subject
	 * @de Betreff
	 */
	public static ResKey PREVIEW_SUBJECT;

	/**
	 * @en Text
	 * @de Text
	 */
	public static ResKey PREVIEW_TEXT;

	/**
	 * @en Date
	 * @de Datum
	 */
	public static ResKey FORWARDED_DATE;

	/**
	 * @en Forwarded message
	 * @de Weitergeleitete Nachricht
	 */
	public static ResKey FORWARDED_MESSAGE;

	/**
	 * @en Mailbox
	 * @de Postfach
	 */
	public static ResKey PREVIEW_MAILBOX;

	/**
	 * @en Move to folder
	 * @de In den Ordner verschieben
	 */
	public static ResKey PREVIEW_FOLDER;

	/**
	 * @en Mails
	 * @de E-Mails
	 */
	public static ResKey PREVIEW_MAILS;

	/**
	 * @en Mark as
	 * @de Markieren als
	 */
	public static ResKey PREVIEW_MARK;

	/**
	 * @en read
	 * @de gelesen
	 */
	public static ResKey MARK_READ;

	/**
	 * @en unread
	 * @de ungelesen
	 */
	public static ResKey MARK_UNREAD;

	/**
	 * @en important
	 * @de wichtig
	 */
	public static ResKey MARK_FLAGGED;

	/**
	 * @en not important
	 * @de nicht wichtig
	 */
	public static ResKey MARK_NOT_FLAGGED;

	static {
		initConstants(I18NConstants.class);
	}

}
