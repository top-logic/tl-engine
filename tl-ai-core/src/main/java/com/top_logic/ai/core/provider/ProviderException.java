/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;

/**
 * Exception thrown by {@link LLMProvider} on API or network errors.
 *
 * <p>The {@link #kind()} classifies the error for the agent loop to decide
 * whether to retry, compact, or report.</p>
 */
public class ProviderException extends Exception {

	private static final long serialVersionUID = 1L;

	/**
	 * Classification of the error.
	 */
	public enum Kind {

		/** 429 — rate limited. Check {@link ProviderException#retryAfter() retryAfter()}. */
		RATE_LIMITED,

		/** 402 — billing or payment issue. Terminal, not retryable. */
		BILLING,

		/**
		 * The usage limit of the provider account is exhausted: a spend limit or quota over a longer
		 * period, such as a month.
		 *
		 * <p>
		 * Unlike {@link #RATE_LIMITED}, waiting for a moment does not help: every call fails until the
		 * limit is renewed or raised at the provider.
		 * </p>
		 *
		 * @see ProviderException#limitEnd()
		 */
		USAGE_LIMIT,

		/** 529 or 5xx — provider overloaded or temporarily unavailable. */
		OVERLOADED,

		/** Request too large for the model's context window. */
		CONTEXT_WINDOW_EXCEEDED,

		/** 401/403 — the provider rejected the credentials sent: an invalid or expired API key. */
		AUTHENTICATION,

		/**
		 * The provider has no credentials, so it was not called.
		 *
		 * <p>
		 * Unlike {@link #AUTHENTICATION}, no key was sent and none was rejected: the secret the
		 * provider needs is not configured. The message names the secret to provide.
		 * </p>
		 */
		NO_CREDENTIALS,

		/** 400 — malformed request. */
		INVALID_REQUEST,

		/** Unclassified error. */
		UNKNOWN
	}

	private final Kind _kind;

	private final int _statusCode;

	private final Duration _retryAfter;

	private final String _requestId;

	private final Instant _limitEnd;

	private final ResKey _errorKey;

	/** Creates a {@link ProviderException}. */
	public ProviderException(Kind kind, int statusCode, String message) {
		this(kind, statusCode, message, null, null, null);
	}

	/** Creates a {@link ProviderException}. */
	public ProviderException(Kind kind, int statusCode, String message, Throwable cause) {
		this(kind, statusCode, message, null, null, cause);
	}

	/** Creates a {@link ProviderException}. */
	public ProviderException(Kind kind, int statusCode, String message, Duration retryAfter, Throwable cause) {
		this(kind, statusCode, message, retryAfter, null, cause);
	}

	/** Creates a {@link ProviderException}. */
	public ProviderException(Kind kind, int statusCode, String message, Duration retryAfter,
			String requestId, Throwable cause) {
		this(kind, statusCode, message, retryAfter, requestId, null, cause);
	}

	/**
	 * Creates a {@link ProviderException}.
	 *
	 * @param limitEnd
	 *        See {@link #limitEnd()}.
	 */
	public ProviderException(Kind kind, int statusCode, String message, Duration retryAfter,
			String requestId, Instant limitEnd, Throwable cause) {
		super(message, cause);
		_kind = kind;
		_statusCode = statusCode;
		_retryAfter = retryAfter;
		_requestId = requestId;
		_limitEnd = limitEnd;
		_errorKey = kind == Kind.USAGE_LIMIT ? usageLimitKey(limitEnd) : null;
	}

	/**
	 * Creates a {@link ProviderException} that has a message for the user, not the words of a
	 * provider.
	 *
	 * <p>
	 * The message travels as resource key and is translated where it is displayed, see
	 * {@link #errorKey()}. {@link #getMessage()} is its text in the language of the log.
	 * </p>
	 */
	public ProviderException(Kind kind, int statusCode, ResKey errorKey) {
		super(logText(errorKey));
		_kind = kind;
		_statusCode = statusCode;
		_retryAfter = null;
		_requestId = null;
		_limitEnd = null;
		_errorKey = errorKey;
	}

	private static ResKey usageLimitKey(Instant limitEnd) {
		return limitEnd == null ? I18NConstants.ERROR_USAGE_LIMIT_EXHAUSTED
			: I18NConstants.ERROR_USAGE_LIMIT_EXHAUSTED__END.fill(Date.from(limitEnd));
	}

	private static String logText(ResKey key) {
		ResourcesModule.Module module = ResourcesModule.Module.INSTANCE;
		return module.isActive() ? module.getImplementationInstance().getLogBundle().getString(key)
			: key.toString();
	}

	/** The error category. */
	public Kind kind() {
		return _kind;
	}

	/** The HTTP status code from the provider, or -1 if unavailable. */
	public int statusCode() {
		return _statusCode;
	}

	/**
	 * Suggested wait time before retrying, or {@code null} if unknown.
	 */
	public Duration retryAfter() {
		return _retryAfter;
	}

	/**
	 * The ID the provider gave the request in a header of its response, or {@code null}.
	 */
	public String requestId() {
		return _requestId;
	}

	/**
	 * When the exhausted limit of a failure of kind {@link Kind#USAGE_LIMIT} is renewed;
	 * {@code null} if the provider does not tell, and for every other kind.
	 */
	public Instant limitEnd() {
		return _limitEnd;
	}

	/**
	 * The message for the user, translated where it is displayed; {@code null} for a failure
	 * described by the provider's own words, which are {@link #getMessage()}.
	 *
	 * <p>
	 * A failure of kind {@link Kind#USAGE_LIMIT} has both: {@link #getMessage()} is what the provider
	 * said, this key says what it means for the user.
	 * </p>
	 */
	public ResKey errorKey() {
		return _errorKey;
	}
}
