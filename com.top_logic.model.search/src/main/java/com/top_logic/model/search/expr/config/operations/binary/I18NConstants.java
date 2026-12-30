/*
 * SPDX-FileCopyrightText: 2023 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.binary;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKey2;
import com.top_logic.layout.I18NConstantsBase;

/**
 * Internationalization constants for this package.
 */
public class I18NConstants extends I18NConstantsBase {

	/**
	 * @en Invalid content type "{0}" specified: {1}
	 */
	public static ResKey2 ERROR_INVALID_CONTENT_TYPE_SPECIFIED__VALUE_MSG;

	/**
	 * @en Binary data expected in "{1}" but got "{0}".
	 */
	public static ResKey2 ERROR_BINARY_DATA_EXPECTED__ACTUAL_EXPR;

	/**
	 * @en Conversion in "{1}" failed: {0}
	 */
	public static ResKey2 ERROR_CONVERSION_FAILED__MSG_EXPR;

	/**
	 * @en Headers should be in the same row "{1}" but got "{0}".
	 */
	public static ResKey2 ERROR_INVALID_CELL_ENTRY__VALUE_MSG;

	/**
	 * @en Given content type "{0}" is not supported.
	 */
	public static ResKey1 ERROR_UNSUPPORTED_CONTENT_TYPE__VALUE_MSG;

	/**
	 * @en Failed to unzip data from "{0}": {1}
	 */
	public static ResKey2 ERROR_UNZIP_FAILED__NAME_MSG;

	/**
	 * @en Instance import of file "{0}" failed.
	 */
	public static ResKey1 INSTANCE_IMPORT_FAILED__FILE;

	/**
	 * @en Instance import of file "{0}" failed: {1}
	 */
	public static ResKey2 INSTANCE_IMPORT_FAILED__FILE_MSG;

	/**
	 * @en An instance import cannot update existing objects and create transient objects at the same time. Use either "update" or "transient".
	 */
	public static ResKey ERROR_INSTANCE_IMPORT_TRANSIENT_UPDATE;

	/**
	 * @en The object "{0}" cannot be replaced by a new one: You may not see all of its values, and the file does not tell which object it describes.
	 */
	public static ResKey1 ERROR_REPLACED_OBJECT_NOT_READABLE__OBJECT;

	/**
	 * @en Cannot create cell at "{0}" - it is within existing merged region "{1}".
	 */
	public static ResKey2 ERROR_CELL_CONFLICT;

	/**
	 * @en Invalid style attribute.
	 */
	public static ResKey ERROR_INVALID_STYLE_ATTRIBUTE;

	/**
	 * @en Failed to render HTML content: {0}
	 */
	public static ResKey1 ERROR_HTML_RENDER_FAILED__MSG;

	/**
	 * @en Failed to generate PDF: {0}
	 */
	public static ResKey1 ERROR_PDF_GENERATION_FAILED__MSG;

	/**
	 * @en Invalid page size: {0}. Valid values are: {1}
	 */
	public static ResKey2 ERROR_INVALID_PAGE_SIZE__VALUE_VALID;

	/**
	 * @en Binary data must have content type 'text/html', 'text/plain', or 'image/svg+xml', but
	 *     got: {0}
	 */
	public static ResKey1 ERROR_INVALID_BINARY_CONTENT_TYPE__TYPE;

	/**
	 * @en Invalid size format in value "{0}": The value must either be a number in pixels or a size
	 *     specification like "10mm", "1cm", "0.5in".
	 */
	public static ResKey1 INVALID_SIZE_FORMAT__VALUE;

	static {
		initConstants(I18NConstants.class);
	}
}
