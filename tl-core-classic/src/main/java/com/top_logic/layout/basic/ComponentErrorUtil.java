/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.basic;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.DisplayContext;
import com.top_logic.mig.html.layout.ComponentContentHandler;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.mig.html.layout.tag.JSPErrorUtil;

/**
 * Reports errors that occurred while rendering a {@link LayoutComponent}.
 * 
 * @see RenderErrorUtil
 */
public class ComponentErrorUtil {

	/**
	 * Attribute, that holds the {@link Throwable} caught during rendering.
	 */
	public static final String RENDERING_ERROR_ATTRIBUTE = "renderingError";

	/**
	 * Attribute, that holds an error message reported during rendering.
	 */
	public static final String RENDERING_ERROR_MESSAGE_ATTRIBUTE = "errorMessage";

	private static final String ERROR_JSP = "/jsp/display/error/JspErrorPage.jsp";

	/**
	 * Reports an error during component rendering.
	 * 
	 * @param context
	 *        The current rendering {@link DisplayContext}.
	 * @param out
	 *        The {@link TagWriter} that has potentially been written to.
	 * @param component
	 *        The context {@link LayoutComponent}.
	 * @param tagDepthBefore
	 *        The tag depth to restore after reporting the error.
	 * @param ex
	 *        The {@link Throwable} caught.
	 */
	public static void reportComponentRenderingError(DisplayContext context, TagWriter out, LayoutComponent component,
			int tagDepthBefore, Throwable ex) throws IOException {
		String errorMessage = ExceptionUtil.createErrorMessage(
			"Unable to render component " + JSPErrorUtil.getComponentInformation(component) + ".", ex);
		reportComponentRenderingError(context, out, tagDepthBefore, errorMessage, ex);
	}

	/**
	 * Reports an error during component rendering.
	 * 
	 * @param context
	 *        The current rendering {@link DisplayContext}.
	 * @param out
	 *        The {@link TagWriter} that has potentially been written to.
	 * @param tagDepthBefore
	 *        The tag depth to restore after reporting the error.
	 * @param errorMessage
	 *        The message to report.
	 * @param ex
	 *        An optional {@link Throwable} that was caught.
	 */
	public static void reportComponentRenderingError(DisplayContext context, TagWriter out, int tagDepthBefore,
			String errorMessage, Throwable ex) throws IOException {
		if (noOutputWritten(out)) {
			try {
				HttpServletRequest asRequest = context.asRequest();
				asRequest.setAttribute(RENDERING_ERROR_ATTRIBUTE, ex);
				asRequest.setAttribute(RENDERING_ERROR_MESSAGE_ATTRIBUTE, errorMessage);
				context.asServletContext().getRequestDispatcher(ERROR_JSP).include(asRequest, context.asResponse());
			} catch (ServletException servletException) {
				// Ignore
			}
		} else {
			out.endAll(tagDepthBefore);
			RenderErrorUtil.produceErrorOutput(context, out,
				com.top_logic.layout.form.component.I18NConstants.ERROR_VIEW_CREATION, errorMessage, ex,
				ComponentContentHandler.class);
		}
	}

	private static boolean noOutputWritten(TagWriter out) {
		return out.getDepth() == 0;
	}

}
