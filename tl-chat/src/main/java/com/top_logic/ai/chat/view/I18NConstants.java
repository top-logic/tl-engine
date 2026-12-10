/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import com.top_logic.basic.i18n.CustomKey;
import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;

/**
 * I18N constants of the chat view elements.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * Title of the presentation pane while it shows several objects rather than one.
	 *
	 * <p>
	 * One object titles the pane with its own label; a set of them has no label of its own, and the
	 * count is the one true thing that can be said about it without reading the objects.
	 * </p>
	 *
	 * @en {0} objects
	 * @de {0} Objekte
	 */
	public static ResKey1 PANE_TITLE_OBJECTS__COUNT;

	/**
	 * Title of the presentation pane while it shows a table or a chart of objects of one type, and the
	 * agent named no title of its own.
	 *
	 * @en {0} ({1})
	 * @de {0} ({1})
	 */
	public static ResKey2 PANE_TITLE_TYPE__TYPE_COUNT;

	/**
	 * Title of the presentation pane while it shows a chart or a table of data the agent computed, and the
	 * agent named no title of its own.
	 *
	 * @en Analysis
	 * @de Auswertung
	 */
	public static ResKey PANE_TITLE_DATA;

	/**
	 * Header of the column of a data table that names each row, for data whose labels carry no
	 * name of their own.
	 *
	 * @en Label
	 * @de Bezeichnung
	 */
	public static ResKey PANE_COLUMN_LABEL;

	/**
	 * Header of the column of a data table holding the one series of numbers, when nothing names it.
	 *
	 * @en Value
	 * @de Wert
	 */
	public static ResKey PANE_COLUMN_VALUE;

	/**
	 * A file was not attached to a message because the conversation does not accept its type.
	 *
	 * @en {0}: this file type cannot be attached. Allowed types: {1}.
	 * @de {0}: Dieser Dateityp kann nicht angehängt werden. Erlaubte Typen: {1}.
	 */
	public static ResKey2 ERROR_ATTACHMENT_TYPE__FILE_TYPES;

	/**
	 * A message with files is not sent because its model takes neither images nor PDF documents.
	 *
	 * @en The model {0} takes no attachments.
	 * @de Das Modell {0} nimmt keine Anhänge an.
	 */
	public static ResKey1 ERROR_MODEL_TAKES_NO_ATTACHMENTS__MODEL;

	/**
	 * A message with an image is not sent because its model takes no images.
	 *
	 * @en The model {0} takes no images.
	 * @de Das Modell {0} nimmt keine Bilder an.
	 */
	public static ResKey1 ERROR_MODEL_TAKES_NO_IMAGES__MODEL;

	/**
	 * A message with a PDF document is not sent because its model takes no PDF documents.
	 *
	 * @en The model {0} takes no PDF documents.
	 * @de Das Modell {0} nimmt keine PDF-Dokumente an.
	 */
	public static ResKey1 ERROR_MODEL_TAKES_NO_PDF__MODEL;

	/**
	 * A file was not attached to a message because it is larger than a message may carry.
	 *
	 * @en {0}: larger than {1}.
	 * @de {0}: Größer als {1}.
	 */
	public static ResKey2 ERROR_ATTACHMENT_TOO_LARGE__FILE_MAX;

	/**
	 * A file was not attached to a message because the files of the message together would be larger
	 * than a message may carry.
	 *
	 * @en {0}: the files of one message may be at most {1} in all.
	 * @de {0}: Die Dateien einer Nachricht dürfen zusammen höchstens {1} groß sein.
	 */
	public static ResKey2 ERROR_MESSAGE_TOO_LARGE__FILE_MAX;

	/**
	 * A file was not attached to a message because the message already carries as many files as it
	 * may.
	 *
	 * @en {0}: at most {1} files can be attached to one message.
	 * @de {0}: An eine Nachricht können höchstens {1} Dateien angehängt werden.
	 */
	public static ResKey2 ERROR_TOO_MANY_ATTACHMENTS__FILE_MAX;

	/**
	 * Commit message of the transaction in which the first message of a conversation creates the
	 * conversation's subject.
	 *
	 * @en Created the subject of a chat.
	 * @de Bezugsobjekt eines Chats angelegt.
	 */
	public static ResKey CREATED_CHAT_SUBJECT;

	/**
	 * Commit message of the transaction deleting the subject a first message created for a
	 * conversation that could not be created.
	 *
	 * @en Deleted the subject of a chat that could not be created.
	 * @de Bezugsobjekt eines Chats gelöscht, der nicht angelegt werden konnte.
	 */
	public static ResKey DISCARDED_CHAT_SUBJECT;

	/**
	 * The subject factory of a chat created no object of the configured subject type, so the first
	 * message was not sent.
	 *
	 * @en The chat could not be started: its subject factory created no object of type {0}.
	 * @de Der Chat konnte nicht begonnen werden: Seine Fabrik für das Bezugsobjekt hat kein Objekt vom Typ {0} angelegt.
	 */
	public static ResKey1 ERROR_SUBJECT_NOT_OF_TYPE__TYPE;

	/**
	 * A {@code <chat>} holds a number of elements other than one; it only names the conversation of
	 * its content and lays nothing out.
	 *
	 * @en A &lt;chat&gt; holds exactly one element, but holds {0} (at {1}). It only names the
	 *     conversation of its content; several elements go into a layout element as its only
	 *     content, e.g. &lt;split-panel&gt; or &lt;stack&gt;.
	 * @de Ein &lt;chat&gt; enthält genau ein Element, enthält aber {0} (bei {1}). Er legt nur das
	 *     Gespräch seines Inhalts fest; mehrere Elemente kommen in ein Layout-Element als seinen
	 *     einzigen Inhalt, z.B. &lt;split-panel&gt; oder &lt;stack&gt;.
	 */
	public static ResKey2 ERROR_CHAT_CONTENT__COUNT_LOCATION;

	/**
	 * A sign-in at a service from the chat is sent by a script or by an agent that operates the
	 * page instead of the browser of the person.
	 *
	 * @en A person signs in to a service only in their own browser.
	 * @de Bei einem Dienst meldet sich eine Person nur im eigenen Browser an.
	 */
	public static ResKey ERROR_SIGN_IN_ONLY_IN_BROWSER;

	// -- Client-side i18n keys of the presentation pane --

	/**
	 * @en Back
	 */
	@CustomKey("js.presentationPane.back")
	public static ResKey JS_PRESENTATION_PANE_BACK;

	/**
	 * @en Close
	 */
	@CustomKey("js.presentationPane.close")
	public static ResKey JS_PRESENTATION_PANE_CLOSE;

	static {
		initConstants(I18NConstants.class);
	}
}
