/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.document;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en Markdown
	 * @de Markdown
	 */
	public static ResKey FORMAT_MARKDOWN;

	/**
	 * @en HTML
	 * @de HTML
	 */
	public static ResKey FORMAT_HTML;

	/**
	 * @en PDF
	 * @de PDF
	 */
	public static ResKey FORMAT_PDF;

	/**
	 * @en "{0}" is no document an agent wrote.
	 * @de "{0}" ist kein Dokument, das ein Agent geschrieben hat.
	 */
	public static ResKey1 ERROR_NO_DOCUMENT__OBJECT;

	/**
	 * @en A document of kind "{0}" is not exported as "{1}".
	 * @de Ein Dokument der Art "{0}" wird nicht als "{1}" exportiert.
	 */
	public static ResKey2 ERROR_NO_SUCH_FORMAT__KIND_FORMAT;

	/**
	 * @en The PDF document could not be created: {0}
	 * @de Das PDF-Dokument konnte nicht erzeugt werden: {0}
	 */
	public static ResKey1 ERROR_PDF_FAILED__REASON;

	/**
	 * @en The script changes data: "{0}" creates, sets, deletes or has another side effect. The script
	 *     of a document only reads. Remove the writing part.
	 * @de Das Skript ändert Daten: "{0}" erzeugt, setzt, löscht oder hat einen anderen Seiteneffekt.
	 *     Das Skript eines Dokuments liest nur. Entfernen Sie den schreibenden Teil.
	 */
	public static ResKey1 ERROR_SCRIPT_CHANGES_DATA__FUNCTION;

	/**
	 * @en The script failed: {0}
	 * @de Das Skript ist fehlgeschlagen: {0}
	 */
	public static ResKey1 ERROR_SCRIPT_FAILED__REASON;

	/**
	 * @en The script must return a file (e.g. of pptDeck(), excelFile() or pdfFile()), but returned
	 *     "{0}".
	 * @de Das Skript muss eine Datei liefern (z.B. von pptDeck(), excelFile() oder pdfFile()), hat
	 *     aber „{0}“ geliefert.
	 */
	public static ResKey1 ERROR_SCRIPT_NO_FILE__RESULT;

	/**
	 * @en The script must return a file (e.g. of pptDeck(), excelFile() or pdfFile()), but returned
	 *     nothing.
	 * @de Das Skript muss eine Datei liefern (z.B. von pptDeck(), excelFile() oder pdfFile()), hat
	 *     aber nichts geliefert.
	 */
	public static ResKey ERROR_SCRIPT_RETURNED_NOTHING;

	/**
	 * @en The document has no file yet.
	 * @de Das Dokument hat noch keine Datei.
	 */
	public static ResKey NO_FILE;

	/**
	 * @en Use the download button to get the file.
	 * @de Mit der Schaltfläche zum Herunterladen erhalten Sie die Datei.
	 */
	public static ResKey FILE_CARD_HINT;

	static {
		initConstants(I18NConstants.class);
	}
}
