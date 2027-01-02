/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.formeditor.export.pdf.script;

import static com.top_logic.model.search.expr.SearchExpression.*;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.layout.formeditor.export.pdf.PDFData;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.operations.CallDependent;
import com.top_logic.model.search.expr.config.operations.CallProperties;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.model.search.expr.config.operations.Unfiltered;

/**
 * TL-Script functions exporting objects as PDF document.
 */
@ScriptPrefix("")
public class PdfExportFunctions extends TLScriptFunctions {

	/**
	 * Creates a PDF export with the specified name from the specified object. The object will be
	 * printed using the form definition annotated to its type. If the model type does not have a
	 * form definition, a default form is created which contains all visible properties of the type.
	 *
	 * <p>
	 * A form definition for export is stored using the "PDF export definition"
	 * <a class="tlObject" href="?page=classAnnotations">annotation</a> on the type of the object to be exported.
	 * </p>
	 *
	 * @param input
	 *        The object to be printed. Type: Subject object.
	 * @param name
	 *        The file name of the generated PDF file. Type: String.
	 * @return The PDF document, <code>null</code> for the input <code>null</code>.
	 */
	@Label("PDF object export")
	@SideEffectFree
	@Unfiltered
	@CallDependent(CallProperties.ConstantForNull.class)
	public static BinaryDataSource pdfExport(@Mandatory Object input, @StringDefault("export.pdf") Object name) {
		TLObject exportObject = asTLObject(CALL, input);
		return exportObject == null ? null : new PDFData(asString(name), exportObject);
	}

}
