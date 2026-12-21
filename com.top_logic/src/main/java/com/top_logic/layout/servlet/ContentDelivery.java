/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.servlet;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;

import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.basic.io.ShieldedOutputStream;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.util.TopLogicServlet;

/**
 * Sends the content of a file as the body of a response.
 *
 * @see ContentDisposition
 */
public class ContentDelivery {

	/**
	 * Sends the content of the given file as the complete body of the given response.
	 *
	 * <p>
	 * The headers describing the content are up to the caller and must be set before.
	 * </p>
	 *
	 * <p>
	 * If producing the content fails, the response is not completed and the failure is passed on:
	 * The servlet container answers with an error, or breaks the connection, if a part of the content
	 * was already sent. The browser reports a failed download in both cases, instead of saving a
	 * truncated file.
	 * </p>
	 *
	 * @throws IOException
	 *         If the client does not accept the content.
	 * @throws UncheckedIOException
	 *         If producing the content fails with an {@link IOException}. {@link TopLogicServlet}
	 *         might take a plain {@link IOException} for a client that has gone, which would complete
	 *         the response regularly.
	 */
	public static void sendContent(HttpServletResponse response, BinaryDataSource data) throws IOException {
		OutputStream out = response.getOutputStream();
		ShieldedOutputStream body = new ShieldedOutputStream(out);
		try {
			data.deliverTo(body);
		} catch (IOException ex) {
			if (body.hasFailed()) {
				throw ex;
			}
			throw new UncheckedIOException(ex);
		}
		out.close();
	}

}
