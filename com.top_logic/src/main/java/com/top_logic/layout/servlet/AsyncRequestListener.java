/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.servlet;

import java.io.IOException;

import jakarta.servlet.AsyncContext;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;

import com.top_logic.basic.Logger;

/**
 * Ends an asynchronous request that failed, so that the servlet container does not dispatch it to
 * the error page of the application.
 *
 * <p>
 * The container reports a failure of the request to its listeners. A request none of them completes
 * counts as not handled: the container renders the error page, which logs the failure as an error
 * with its stack trace. A client that closes its connection - the user closes the browser, a phone
 * loses its network - is such a failure, although nothing is wrong. It is reported as an
 * {@link IOException} and is not logged as an error here. Every other failure is.
 * </p>
 *
 * <p>
 * Whatever is bound to the request is released in {@link #requestEnded()}.
 * </p>
 */
public class AsyncRequestListener implements AsyncListener {

	private final AsyncContext _context;

	private final String _description;

	/**
	 * Creates an {@link AsyncRequestListener}.
	 *
	 * @param context
	 *        The context of the request to listen to.
	 * @param description
	 *        What the request is for, to name it in the log.
	 */
	public AsyncRequestListener(AsyncContext context, String description) {
		_context = context;
		_description = description;
	}

	/**
	 * The context of the request.
	 */
	protected final AsyncContext getContext() {
		return _context;
	}

	/**
	 * Releases what is bound to the request, called when it is completed, timed out or failed.
	 *
	 * <p>
	 * May be called several times: a failed request is completed afterwards. An exception is logged
	 * and does not keep the request from being completed.
	 * </p>
	 */
	protected void requestEnded() {
		// Nothing is bound to the request.
	}

	@Override
	public final void onComplete(AsyncEvent event) {
		release();
	}

	@Override
	public final void onTimeout(AsyncEvent event) {
		release();
	}

	@Override
	public final void onError(AsyncEvent event) {
		try {
			release();
			logFailure(event.getThrowable());
		} finally {
			complete(_context);
		}
	}

	@Override
	public final void onStartAsync(AsyncEvent event) {
		// Nothing to do.
	}

	private void release() {
		try {
			requestEnded();
		} catch (RuntimeException | Error ex) {
			Logger.error(_description + ": failed to release the ended request.", ex, AsyncRequestListener.class);
		}
	}

	private void logFailure(Throwable failure) {
		if (failure instanceof IOException) {
			Logger.debug(() -> _description + ": the client closed the connection: " + failure.getMessage(),
				AsyncRequestListener.class);
		} else {
			Logger.error(_description + " failed.", failure, AsyncRequestListener.class);
		}
	}

	/**
	 * Completes the given request, unless it is already completed.
	 */
	public static void complete(AsyncContext context) {
		try {
			context.complete();
		} catch (RuntimeException ex) {
			// Already completed, possibly by another thread.
		}
	}

}
