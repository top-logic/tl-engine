/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker;

import java.net.HttpURLConnection;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.time.Duration;

import com.fasterxml.jackson.core.JacksonException;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.credential.HttpClients;
import com.top_logic.basic.credential.RequestAuthentication;
import com.top_logic.util.error.TopLogicException;

/**
 * Base of the access to the API of an issue tracker through a client library, e.g. one generated from
 * the description of the API.
 *
 * <p>
 * It adds the credentials of the connection to the requests, repeats a request with fresh credentials
 * if the server rejects them, and translates a {@link RequestFailure} to the errors of
 * {@link IssueTracker}, so that all kinds of trackers report the same situation in the same way.
 * </p>
 *
 * @implNote A subclass passes {@link #prepare(java.net.http.HttpRequest.Builder)} to the client
 *           library as interceptor of its requests, builds the library's HTTP client from
 *           {@link #httpClient(Duration)}, which has the client TLS of the connection, and performs
 *           every request within {@link #call(Request)}.
 */
public abstract class TrackerClient {

	/**
	 * The status of an answer refusing a request for its size.
	 */
	public static final int HTTP_TOO_LARGE = 413;

	/**
	 * The most characters of an answer in an unknown format that an error shows.
	 */
	private static final int MAX_MESSAGE = 300;

	/**
	 * A request of the client library.
	 */
	@FunctionalInterface
	public interface Request<T> {

		/**
		 * Sends the request.
		 *
		 * @return The answer.
		 * @throws Exception
		 *         The exception of the client library for a request that failed.
		 */
		T send() throws Exception;

	}

	private final TrackerConnectionSettings _settings;

	/**
	 * Creates a {@link TrackerClient}.
	 *
	 * @param settings
	 *        The server and the credentials of the connection.
	 */
	protected TrackerClient(TrackerConnectionSettings settings) {
		_settings = settings;
	}

	/**
	 * The {@link TrackerConnectionSettings#url() URL} of the server.
	 */
	public final String url() {
		return _settings.url();
	}

	/**
	 * The HTTP client of the client library.
	 *
	 * <p>
	 * It uses the {@link TrackerConnectionSettings#tls() client TLS} of the connection. It follows no
	 * redirect: the credentials go to the server of the connection only.
	 * </p>
	 *
	 * @param timeout
	 *        How long connecting to the server may take.
	 */
	protected final HttpClient.Builder httpClient(Duration timeout) {
		return HttpClients.newBuilder(_settings.tls()).connectTimeout(timeout).followRedirects(HttpClient.Redirect.NEVER);
	}

	/**
	 * Adds the credentials of the connection to the given request.
	 *
	 * @throws TopLogicException
	 *         If the credentials cannot be read.
	 */
	protected void prepare(HttpRequest.Builder request) {
		authenticate(RequestAuthentication.of(request));
	}

	/**
	 * Adds the credentials of the connection to the given request.
	 *
	 * @throws TopLogicException
	 *         If the credentials cannot be read.
	 */
	protected final void authenticate(RequestAuthentication request) {
		_settings.authenticate(request);
	}

	/**
	 * Performs a request. If the server rejects the credentials, they may have been replaced or have
	 * expired: the request is sent once more with fresh ones.
	 *
	 * @throws RequestFailure
	 *         If the request failed.
	 */
	public final <T> T call(Request<T> request) throws RequestFailure {
		try {
			return send(request);
		} catch (RequestFailure ex) {
			if (!isRejected(ex)) {
				throw ex;
			}
		}
		try {
			return send(request);
		} catch (RequestFailure ex) {
			isRejected(ex);
			throw ex;
		}
	}

	/**
	 * Whether the server rejected the credentials, which are not used again then.
	 */
	private boolean isRejected(RequestFailure ex) {
		if (ex.status() != HttpURLConnection.HTTP_UNAUTHORIZED) {
			return false;
		}
		_settings.credentials().invalidate();
		return true;
	}

	private <T> T send(Request<T> request) throws RequestFailure {
		try {
			return request.send();
		} catch (Exception ex) {
			RequestFailure failure = failure(ex);
			if (failure != null) {
				throw failure;
			}
			if (ex instanceof RuntimeException unexpected) {
				throw unexpected;
			}
			throw new IllegalStateException(ex);
		}
	}

	/**
	 * The failure an exception of the client library reports.
	 *
	 * @return {@code null} if the exception does not report a failed request.
	 */
	protected abstract RequestFailure failure(Exception ex);

	/**
	 * What the server answered to a failed request, for a message a user reads.
	 *
	 * <p>
	 * By default the beginning of the {@link RequestFailure#body() body}, or the status for an answer
	 * without body.
	 * </p>
	 */
	public String message(RequestFailure failure) {
		String body = failure.body();
		if (body == null || body.isBlank()) {
			return failure.getMessage();
		}
		String text = body.strip();
		return text.length() > MAX_MESSAGE ? text.substring(0, MAX_MESSAGE) + "..." : text;
	}

	/**
	 * Whether the server rejected the credentials of the request.
	 *
	 * <p>
	 * By default for the status 401.
	 * </p>
	 */
	protected boolean isAuthentication(RequestFailure failure) {
		return failure.status() == HttpURLConnection.HTTP_UNAUTHORIZED;
	}

	/**
	 * Whether the credentials do not permit the request.
	 *
	 * <p>
	 * By default for the status 403.
	 * </p>
	 */
	protected boolean isPermissionDenied(RequestFailure failure) {
		return failure.status() == HttpURLConnection.HTTP_FORBIDDEN;
	}

	/**
	 * Whether the server gave an answer the client library could not read, e.g. a page of HTML.
	 *
	 * <p>
	 * By default for an answer that is not the expected JSON.
	 * </p>
	 *
	 * @param cause
	 *        Why there is {@link RequestFailure#NO_RESPONSE no usable answer}.
	 */
	protected boolean isUnreadable(Throwable cause) {
		return ExceptionUtil.getCauseChain(cause).stream().anyMatch(JacksonException.class::isInstance);
	}

	/**
	 * The error of a failed request.
	 *
	 * @param failure
	 *        The failure.
	 * @param place
	 *        The place whose issues the request was about, {@code null} for none.
	 * @return The error to throw.
	 */
	public TopLogicException refusal(RequestFailure failure, String place) {
		if (failure.status() == RequestFailure.NO_RESPONSE) {
			Throwable cause = failure.getCause() == null ? failure : failure.getCause();
			if (isUnreadable(cause)) {
				return new TopLogicException(
					I18NConstants.ERROR_UNEXPECTED_ANSWER__TRACKER_PROBLEM.fill(url(), ExceptionUtil.reasonKey(cause)));
			}
			return TrackerFailures.unreachable(url(), cause, getClass());
		}
		if (isAuthentication(failure)) {
			return new TopLogicException(I18NConstants.ERROR_AUTHENTICATION_FAILED__TRACKER.fill(url()));
		}
		if (place != null && isPermissionDenied(failure)) {
			return new TopLogicException(
				I18NConstants.ERROR_PERMISSION_DENIED__TRACKER_PLACE_PROBLEM.fill(url(), place, message(failure)));
		}
		return new TopLogicException(I18NConstants.ERROR_TRACKER_FAILED__TRACKER_PROBLEM.fill(url(), problem(failure)));
	}

	/**
	 * The error of a failed request to attach a file.
	 *
	 * <p>
	 * An {@link AttachmentException}, except for rejected credentials, which are reported like those of
	 * any other request.
	 * </p>
	 *
	 * @param failure
	 *        The failure.
	 * @param place
	 *        The place of the issue.
	 * @param file
	 *        The name of the file.
	 * @return The error to throw.
	 */
	public TopLogicException attachmentRefusal(RequestFailure failure, String place, String file) {
		int status = failure.status();
		if (status == RequestFailure.NO_RESPONSE) {
			Throwable cause = failure.getCause() == null ? failure : failure.getCause();
			return AttachmentException.notConfirmed(place, file, ExceptionUtil.reasonKey(cause));
		}
		if (status >= HttpURLConnection.HTTP_INTERNAL_ERROR) {
			return AttachmentException.notConfirmed(place, file, problem(failure));
		}
		if (isAuthentication(failure)) {
			return refusal(failure, place);
		}
		if (isPermissionDenied(failure)) {
			return AttachmentException.permissionDenied(place, file);
		}
		if (status == HTTP_TOO_LARGE) {
			return AttachmentException.tooLarge(place, file);
		}
		return AttachmentException.fileRefused(place, file, message(failure));
	}

	private String problem(RequestFailure failure) {
		String message = message(failure);
		return message.equals(failure.getMessage()) ? message : failure.getMessage() + ": " + message;
	}

}
