/*
 * SPDX-FileCopyrightText: 2006 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.services.simpleajax;

import java.io.IOException;

import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.DynamicText;

/**
 * Executes a given snipplet of JavaScript in the context of the client's page.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class JSSnipplet extends ClientAction {
	
	/** The <code>xsi:type</code> of a {@link JSSnipplet}. */
	public static final String JS_SNIPPLET_XSI_TYPE = "JSSnipplet";

	private DynamicText fragment;
	private String code;

	/**
	 * The static JavaScript code, or <code>null</code> if this snipplet uses a dynamic
	 * {@link #getCodeFragment() fragment}.
	 */
	public String getCode() {
		return code;
	}

	/**
	 * The dynamic code fragment, or <code>null</code> if this snipplet uses static
	 * {@link #getCode() code}.
	 */
	public DynamicText getCodeFragment() {
		return fragment;
	}

	/**
	 * Evaluate the given code in the context of the client's page. 
	 */
	public JSSnipplet(String code) {
		this.code = code;
	}

	public JSSnipplet(DynamicText fragment) {
    	this.fragment = fragment;
    }
    
    @Override
	protected String getXSIType() {
		return JS_SNIPPLET_XSI_TYPE;
	}

	@Override
	protected void writeChildrenAsXML(DisplayContext context, TagWriter writer) throws IOException {
		writer.beginTag(AJAXConstants.AJAX_CODE_ELEMENT);
		int currentDepth = writer.getDepth();
		try {
			if (fragment != null) {
				fragment.append(context, writer);
			}
			else {
				writer.writeText(code);
			}
		} catch (Throwable throwable) {
			writer.endAll(currentDepth);
			Logger.error("Could not create js snippet (Cause: " + throwable.getMessage(), throwable, this);
		}
		writer.endTag(AJAXConstants.AJAX_CODE_ELEMENT);
	}

	/**
	 * Factory method for creating a {@link ClientAction} that shows an alert
	 * message in the requesting browser.
	 * 
	 * @param message
	 *     The internationalized message to display in the alert.
	 * @return The created {@link ClientAction}. 
	 */
	public static JSSnipplet createAlert(String message) {
		return new JSSnipplet("alert(" + createJSString(message) + ")");
	}

	/**
	 * Factory method for creating a snipplet that reloads its context window.
	 */
	public static JSSnipplet createPageReload() {
		// Note: Must not use a constant, because JSSnipplet is not immutable.
		return new JSSnipplet("window.location.reload();");
	}

	private static String createJSString(String message) {
		return '"' + StringServices.escape(message) + '"';
	}

}
