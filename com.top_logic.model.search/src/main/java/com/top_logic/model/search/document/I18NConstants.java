/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.document;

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
	 */
	public static ResKey FORMAT_MARKDOWN;

	/**
	 * @en HTML
	 */
	public static ResKey FORMAT_HTML;

	/**
	 * @en PDF
	 */
	public static ResKey FORMAT_PDF;

	/**
	 * @en "{0}" is no document: its type has no document annotation.
	 */
	public static ResKey1 ERROR_NO_DOCUMENT__OBJECT;

	/**
	 * @en There is no document kind "{0}". Known kinds: {1}.
	 */
	public static ResKey2 ERROR_NO_SUCH_KIND__KIND_KNOWN;

	/**
	 * @en A document of kind "{0}" is not exported as "{1}".
	 */
	public static ResKey2 ERROR_NO_SUCH_FORMAT__KIND_FORMAT;

	/**
	 * @en The PDF document could not be created: {0}
	 */
	public static ResKey1 ERROR_PDF_FAILED__REASON;

	/**
	 * @en The script changes data: "{0}" creates, sets, deletes or has another side effect. The script
	 *     of a document only reads. Remove the writing part.
	 */
	public static ResKey1 ERROR_SCRIPT_CHANGES_DATA__FUNCTION;

	/**
	 * @en The script failed: {0}
	 */
	public static ResKey1 ERROR_SCRIPT_FAILED__REASON;

	/**
	 * @en The script must return a file (e.g. of pptDeck(), excelFile() or pdfFile()), but returned
	 *     {0}.
	 */
	public static ResKey1 ERROR_SCRIPT_NO_FILE__RESULT;

	/**
	 * @en A document of kind "{1}" stores a file, but the document annotation of "{0}" names no file
	 *     attribute.
	 */
	public static ResKey2 ERROR_NO_FILE_ATTRIBUTE__TYPE_KIND;

	/**
	 * @en The document has no file yet.
	 */
	public static ResKey NO_FILE;

	/**
	 * @en Use the download button to get the file.
	 */
	public static ResKey FILE_CARD_HINT;

	static {
		initConstants(I18NConstants.class);
	}
}
