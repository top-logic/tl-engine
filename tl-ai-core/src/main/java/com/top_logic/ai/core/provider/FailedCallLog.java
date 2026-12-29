/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import com.top_logic.ai.core.provider.ProviderException.Kind;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.basic.Logger;

/**
 * {@link StreamHandler} of one model call that writes a line to the application log if the call fails.
 *
 * <p>
 * The line names the provider, the model, the reason and the request ID. It contains neither the
 * conversation nor credentials: words of the provider that may repeat them are left out, see
 * {@link #loggable(Kind, String)}. A call the user cancelled is no failed one.
 * </p>
 */
class FailedCallLog implements StreamHandler {

	/** The longest message of a provider that is logged completely. */
	private static final int MAX_MESSAGE_LENGTH = 300;

	private final String _provider;

	private final String _model;

	private final StreamHandler _handler;

	private String _requestId;

	private boolean _logged;

	/**
	 * Creates a {@link FailedCallLog}.
	 *
	 * @param provider
	 *        The name of the called provider.
	 * @param model
	 *        The called model.
	 * @param handler
	 *        Receives the events of the call.
	 */
	FailedCallLog(String provider, String model, StreamHandler handler) {
		_provider = provider;
		_model = model;
		_handler = handler;
	}

	/**
	 * Sets the ID the provider gave the request, <code>null</code> if there is none.
	 */
	void setRequestId(String requestId) {
		_requestId = requestId;
	}

	@Override
	public CancellationToken cancellation() {
		return _handler.cancellation();
	}

	@Override
	public void onEvent(StreamEvent event) {
		if (event instanceof StreamEvent.Error error) {
			log(error.kind(), 0, error.message());
		}
		_handler.onEvent(event);
	}

	/**
	 * Logs the failure that ended the call.
	 */
	void failed(ProviderException failure) {
		log(failure.kind(), failure.statusCode(), failure.getMessage());
	}

	private void log(Kind kind, int statusCode, String message) {
		if (_logged || cancellation().isCancelled() || Thread.currentThread().isInterrupted()) {
			return;
		}
		_logged = true;
		String words = loggable(kind, message);
		Logger.warn("Model call failed: provider=" + _provider + " model=" + _model + " kind=" + kind
			+ (statusCode > 0 ? " status=" + statusCode : "")
			+ (_requestId != null ? " requestId=" + _requestId : "")
			+ (words.isEmpty() ? "" : " message=" + words), AbstractStreamingProvider.class);
	}

	/**
	 * The given message in one line, cut to a length fit for the log; empty if it must not be logged.
	 *
	 * <p>
	 * Left out are the message about rejected credentials, which may quote them, and a message that is
	 * the unread body of the response: servers repeat the refused request in it.
	 * </p>
	 */
	static String loggable(Kind kind, String message) {
		if (message == null || kind == Kind.AUTHENTICATION) {
			return "";
		}
		String line = message.strip().replaceAll("\\s+", " ");
		if (line.startsWith("{") || line.startsWith("[") || line.startsWith("<")) {
			return "";
		}
		return line.length() <= MAX_MESSAGE_LENGTH ? line : line.substring(0, MAX_MESSAGE_LENGTH) + "...";
	}
}
