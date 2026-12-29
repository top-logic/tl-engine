/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.taglibs.basic;

import java.io.IOException;

import jakarta.servlet.ServletRequest;
import jakarta.servlet.jsp.PageContext;

import com.top_logic.base.services.simpleajax.RequestUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.event.infoservice.InfoService;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.basic.RenderErrorUtil;
import com.top_logic.layout.form.component.I18NConstants;
import com.top_logic.mig.html.HTMLConstants;

/**
 * Rendering functions of the tags of a JSP page.
 */
public class JspRendering {

	/**
	 * The {@link TagWriter} of the request of the given page.
	 */
	public static TagWriter getTagWriter(PageContext pageContext) {
		ServletRequest request = pageContext.getRequest();
		TagWriter out = RequestUtil.lookupTagWriter(request);
		if (out == null) {
			// The TagWriter must be created with the page's underlying
			// JSPWriter instead of the response writer. Otherwise, the contents
			// generated from the returned TagWriter is output out of order.
			out = new TagWriter(pageContext.getOut());
			RequestUtil.installTagWriter(request, out);
		}
		return out;
	}

	/**
	 * Writes the document type declaration and the opening {@code html} tag of an HTML page.
	 */
	public static void writeHTMLStructureStart(TagWriter out) throws IOException {
		writeDoctype(out);
		writeHtmlStartTag(out);
	}

	/**
	 * Writes the document type declaration of an HTML page.
	 */
	public static void writeDoctype(TagWriter out) throws IOException {
		out.writeContent(HTMLConstants.DOCTYPE_HTML);
	}

	/**
	 * Writes the opening {@code html} tag of an HTML page.
	 */
	public static void writeHtmlStartTag(TagWriter out) throws IOException {
		out.beginBeginTag(HTMLConstants.HTML);
		out.writeAttribute("xmlns", HTMLConstants.XHTML_NS);
		out.endBeginTag();
	}

	/**
	 * Logs the given {@link Throwable} and produces an error fragment, rendered as explanation, that
	 * something went wrong during rendering.
	 */
	public static void produceErrorOutput(PageContext pageContext, String logMessage, Throwable cause, Object caller)
			throws IOException {
		produceErrorOutput(DefaultDisplayContext.getDisplayContext(pageContext), getTagWriter(pageContext), logMessage,
			cause, caller);
	}

	/**
	 * Logs the given {@link Throwable} and produces an error fragment, rendered as explanation, that
	 * something went wrong during rendering.
	 */
	public static void produceErrorOutput(DisplayContext displayContext, TagWriter out, String logMessage,
			Throwable cause, Object caller) throws IOException {
		RenderErrorUtil.produceErrorOutput(displayContext, out, I18NConstants.ERROR_VIEW_CREATION, logMessage, cause,
			caller);
	}

	/**
	 * Writes error message as simple text to the given output.
	 */
	public static void produceFailSafeErrorOutput(TagWriter out, String logMessage, Throwable throwable,
			Class<?> caller) {
		String errorDetail = InfoService.errorDetail(logMessage, throwable);
		Logger.error(errorDetail, throwable, caller);

		out.beginBeginTag(HTMLConstants.PARAGRAPH);
		out.writeAttribute(HTMLConstants.STYLE_ATTR, "font-weight: bold");
		out.endBeginTag();
		out.writeText(errorDetail);
		out.endTag(HTMLConstants.PARAGRAPH);
	}

}
