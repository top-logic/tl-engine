/*
 * SPDX-FileCopyrightText: 2017 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.basic;

import java.io.IOException;


import com.top_logic.basic.Logger;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.event.infoservice.InfoService;
import com.top_logic.layout.DisplayContext;

/**
 * Utility for handling errors, which occurred during rendering.
 * 
 * @author <a href="mailto:sts@top-logic.com">Stefan Steinert</a>
 */
public class RenderErrorUtil {

	/**
	 * Logs the given {@link Throwable}, presents the given {@link ResKey} as {@link InfoService}
	 * message and produces an error fragment, rendered as explanation, that something went wrong
	 * during rendering.
	 * 
	 * @see InfoService#logError(DisplayContext, ResKey, Throwable, Object)
	 * @see #writeErrorFragment(DisplayContext, TagWriter, String, Object)
	 * 
	 */
	public static void produceErrorOutput(DisplayContext context, TagWriter out, ResKey userMessage, String logMessage,
			Throwable throwable, Object caller) throws IOException {
		InfoService.logError(context, userMessage, logMessage, throwable, caller);
		writeErrorFragment(context, out, logMessage, caller);
	}

	/**
	 * Renders an error marker with some explanation as placeholder.
	 * <p>
	 * Does not log the error. If it should be logged, the caller has to log it.
	 * </p>
	 */
	public static final void writeErrorFragment(DisplayContext context, TagWriter out, String errorReason,
			Object caller) throws IOException {
		int currentDepth = out.getDepth();
		try {
			ErrorFragmentGenerator.writeErrorFragment(context, out, errorReason);
		} catch (Throwable exceptionError) {
			out.endAll(currentDepth);
			Logger.error(exceptionError.getMessage(), exceptionError, caller);
		}
	}

}
