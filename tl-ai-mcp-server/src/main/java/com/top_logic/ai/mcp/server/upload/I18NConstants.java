/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.upload;

import com.top_logic.basic.i18n.I18NConstantsBase;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;

/**
 * Messages of the file upload of the MCP server.
 *
 * <p>
 * The answers to an upload are read by the model of an MCP client, so each one says whether the
 * address can still be used and what to do next.
 * </p>
 *
 * @see FileUploadServlet
 */
@SuppressWarnings("javadoc")
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en This upload address does not exist, has expired or has already been used. Nothing was stored.
	 *     Prepare another upload to get a new address.
	 * @de Diese Upload-Adresse gibt es nicht, sie ist abgelaufen oder wurde bereits verwendet. Es wurde
	 *     nichts gespeichert. Bereiten Sie einen weiteren Upload vor, um eine neue Adresse zu erhalten.
	 */
	public static ResKey ERROR_UPLOAD_ADDRESS_INVALID;

	/**
	 * @en The file is larger than the maximum size of {0} ({1} bytes). Nothing was stored. The address
	 *     can still be used until it expires.
	 * @de Die Datei ist größer als die maximale Größe von {0} ({1} Bytes). Es wurde nichts gespeichert.
	 *     Die Adresse kann weiterhin verwendet werden, bis sie abläuft.
	 */
	public static ResKey2 ERROR_UPLOAD_TOO_LARGE__LIMIT_BYTES;

	/**
	 * @en The file did not arrive completely. Nothing was stored. The address can still be used until it
	 *     expires.
	 * @de Die Datei ist nicht vollständig angekommen. Es wurde nichts gespeichert. Die Adresse kann
	 *     weiterhin verwendet werden, bis sie abläuft.
	 */
	public static ResKey ERROR_UPLOAD_INCOMPLETE;

	/**
	 * @en The file was refused: {0} Nothing was stored. The address can still be used until it expires.
	 * @de Die Datei wurde abgelehnt: {0} Es wurde nichts gespeichert. Die Adresse kann weiterhin
	 *     verwendet werden, bis sie abläuft.
	 */
	public static ResKey1 ERROR_UPLOAD_REJECTED__REASON;

	/**
	 * @en The body of the request must be the file itself, not a form containing it: use curl -T, not
	 *     curl -F. Nothing was stored. The address can still be used until it expires.
	 * @de Der Inhalt der Anfrage muss die Datei selbst sein und kein Formular, das sie enthält: Verwenden
	 *     Sie curl -T, nicht curl -F. Es wurde nichts gespeichert. Die Adresse kann weiterhin verwendet
	 *     werden, bis sie abläuft.
	 */
	public static ResKey ERROR_UPLOAD_FORM;

	/**
	 * @en Send the file with one of the HTTP methods {0}.
	 * @de Senden Sie die Datei mit einer der HTTP-Methoden {0}.
	 */
	public static ResKey1 ERROR_UPLOAD_METHOD__ALLOWED;

	/**
	 * @en The application does not accept files at the moment, because its MCP server is switched off.
	 * @de Die Anwendung nimmt zurzeit keine Dateien an, weil ihr MCP-Server ausgeschaltet ist.
	 */
	public static ResKey ERROR_UPLOAD_UNAVAILABLE;

	/**
	 * @en The file could not be stored because of an internal error. The log of the application contains
	 *     the details.
	 * @de Die Datei konnte wegen eines internen Fehlers nicht gespeichert werden. Das Log der Anwendung
	 *     enthält die Details.
	 */
	public static ResKey ERROR_UPLOAD_FAILED;

	/**
	 * @en Prepared the upload of the file "{0}"
	 * @de Upload der Datei „{0}“ vorbereitet
	 */
	public static ResKey1 TX_UPLOAD_PREPARED__NAME;

	/**
	 * @en Uploaded the file "{0}"
	 * @de Datei „{0}“ hochgeladen
	 */
	public static ResKey1 TX_FILE_UPLOADED__NAME;

	/**
	 * @en Deleted an expired file
	 * @de Abgelaufene Datei gelöscht
	 */
	public static ResKey TX_EXPIRED_FILE_DELETED;

	static {
		initConstants(I18NConstants.class);
	}
}
