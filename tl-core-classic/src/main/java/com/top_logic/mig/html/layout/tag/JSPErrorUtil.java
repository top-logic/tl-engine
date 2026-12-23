/*
 * SPDX-FileCopyrightText: 2017 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.mig.html.layout.tag;

import java.io.IOException;

import jakarta.servlet.jsp.PageContext;

import com.top_logic.base.taglibs.basic.JspRendering;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.DisplayContext;
import com.top_logic.mig.html.layout.LayoutComponent;

/**
 * Utility for handling errors, which occurred during JSP rendering.
 * 
 * @author <a href="mailto:sts@top-logic.com">Stefan Steinert</a>
 */
public class JSPErrorUtil {

	/**
	 * Logs the given {@link Throwable} and produces an error fragment, rendered as explanation,
	 * that something went wrong during rendering.
	 */
	public static void produceErrorOutput(PageContext pageContext, String logMessage, Throwable cause,
			Object caller) throws IOException {
		JspRendering.produceErrorOutput(pageContext, logMessage, cause, caller);
	}

	/**
	 * Logs the given {@link Throwable} and produces an error fragment, rendered as explanation,
	 * that something went wrong during rendering.
	 */
	public static void produceErrorOutput(DisplayContext displayContext, TagWriter out, String logMessage,
			Throwable cause, Object caller) throws IOException {
		JspRendering.produceErrorOutput(displayContext, out, logMessage, cause, caller);
	}

	/**
	 * information about component name, component class and reference in layout file.
	 */
	public static String getComponentInformation(LayoutComponent component) {
		String unknownComponent = "unknown";
		if (component != null) {
			try {
				String componentName = component.getName().qualifiedName();
				return "with name '" + componentName + "' (Class: " + component.getClass() + ", Location: "
					+ component.getLocation() + ")";
			} catch (Throwable throwable) {
				return unknownComponent;
			}
		} else {
			return unknownComponent;
		}
	}

	/**
	 * Writes error message as simple text to the given output.
	 */
	public static void produceFailSafeErrorOutput(TagWriter out, String logMessage, Throwable throwable,
			Class<?> caller) {
		JspRendering.produceFailSafeErrorOutput(out, logMessage, throwable, caller);
	}

}
