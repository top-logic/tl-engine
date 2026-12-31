/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker.trac;

import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import org.apache.xmlrpc.XmlRpcException;
import org.apache.xmlrpc.client.XmlRpcClient;
import org.apache.xmlrpc.client.XmlRpcClientConfigImpl;
import org.apache.xmlrpc.client.XmlRpcHttpTransportException;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.tracker.RequestFailure;
import com.top_logic.tracker.TrackerClient;
import com.top_logic.tracker.TrackerConnectionSettings;
import com.top_logic.util.error.TopLogicException;

/**
 * The XML-RPC interface of a Trac (plugin TracXMLRPC) at {@link #RPC_PATH} below the URL of its
 * environment, through Apache XML-RPC with the {@link TracTransportFactory}.
 *
 * <p>
 * A {@link Fault} the Trac answers is left to the caller. A call that does not reach the Trac, or
 * that the Trac answers with an HTTP error, fails with a {@link TopLogicException} naming the
 * reason.
 * </p>
 */
final class TracClient extends TrackerClient {

	/**
	 * Path of the XML-RPC interface below the URL of the environment, behind the authentication of
	 * Trac.
	 */
	static final String RPC_PATH = "login/rpc";

	/** XML-RPC method: the names of the components. */
	static final String COMPONENT_GET_ALL = "ticket.component.getAll";

	/** XML-RPC method: one component by its name. */
	static final String COMPONENT_GET = "ticket.component.get";

	/** XML-RPC method: the IDs of the tickets of a query. */
	static final String TICKET_QUERY = "ticket.query";

	/** XML-RPC method: a ticket, {@code [id, time, changetime, attributes]}. */
	static final String TICKET_GET = "ticket.get";

	/** XML-RPC method: files a ticket, answering its ID. */
	static final String TICKET_CREATE = "ticket.create";

	/** XML-RPC method: changes a ticket through an action of its workflow. */
	static final String TICKET_UPDATE = "ticket.update";

	/** XML-RPC method: the actions of the workflow available to a ticket. */
	static final String TICKET_GET_ACTIONS = "ticket.getActions";

	/** XML-RPC method: attaches a file to a ticket, answering the name it is kept under. */
	static final String TICKET_PUT_ATTACHMENT = "ticket.putAttachment";

	/** XML-RPC method: the changes of a ticket, its comments among them. */
	static final String TICKET_CHANGE_LOG = "ticket.changeLog";

	/** XML-RPC method: several calls in one request. */
	static final String MULTICALL = "system.multicall";

	/** Member of a call of {@link #MULTICALL}: the method. */
	static final String MULTICALL_METHOD = "methodName";

	/** Member of a call of {@link #MULTICALL}: the parameters. */
	static final String MULTICALL_PARAMS = "params";

	/** Member of a fault: its code. */
	static final String FAULT_CODE = "faultCode";

	/** Member of a fault: its message. */
	static final String FAULT_STRING = "faultString";

	/** Fault code of TracXMLRPC for a missing permission. */
	static final int FAULT_PERMISSION = 403;

	/** Fault code of TracXMLRPC for a ticket or component that does not exist. */
	static final int FAULT_NOT_FOUND = 404;

	private static final TimeZone UTC = TimeZone.getTimeZone("UTC");

	private final XmlRpcClient _client;

	/**
	 * Creates a {@link TracClient}; it does not contact the Trac.
	 *
	 * @param settings
	 *        The URL of the environment and the credentials of the connection.
	 * @param timeout
	 *        How long connecting and reading an answer may take.
	 */
	TracClient(TrackerConnectionSettings settings, Duration timeout) {
		super(settings);
		XmlRpcClientConfigImpl config = new XmlRpcClientConfigImpl();
		config.setServerURL(rpcUrl(url()));
		config.setEncoding(StandardCharsets.UTF_8.name());
		config.setTimeZone(UTC);
		config.setEnabledForExtensions(false);
		config.setConnectionTimeout((int) timeout.toMillis());
		config.setReplyTimeout((int) timeout.toMillis());
		_client = new XmlRpcClient();
		_client.setConfig(config);
		_client.setTransportFactory(new TracTransportFactory(_client, httpClient(timeout), this::prepare, timeout));
	}

	private static URL rpcUrl(String url) {
		try {
			return URI.create(url).resolve(RPC_PATH).toURL();
		} catch (MalformedURLException ex) {
			throw new IllegalArgumentException("No URL of a server.", ex);
		}
	}

	/**
	 * Calls a method of the XML-RPC interface.
	 *
	 * @return The answer: a {@link String}, {@link Integer}, {@link java.util.Date}, {@link Map} or
	 *         {@link Object Object[]}.
	 * @throws Fault
	 *         If the Trac answers with a fault.
	 * @throws TopLogicException
	 *         If the Trac cannot be asked, see the class comment.
	 */
	Object invoke(String method, Object... params) throws Fault {
		try {
			return request(method, params);
		} catch (Fault ex) {
			throw ex;
		} catch (RequestFailure ex) {
			throw refusal(ex, null);
		}
	}

	/**
	 * Calls a method of the XML-RPC interface, leaving every failure to the caller.
	 *
	 * @throws RequestFailure
	 *         If the Trac cannot be asked, or a {@link Fault} if it answers with one.
	 */
	Object request(String method, Object... params) throws RequestFailure {
		return call(() -> _client.execute(method, params));
	}

	@Override
	protected RequestFailure failure(Exception ex) {
		if (ex instanceof XmlRpcHttpTransportException http) {
			return new RequestFailure(http.getStatusCode(), null, null, ex);
		}
		if (ex instanceof XmlRpcException rpc) {
			if (rpc.code != 0 && !hasIOCause(ex)) {
				return new Fault(rpc.code, nonNull(ex.getMessage()));
			}
			return new RequestFailure(RequestFailure.NO_RESPONSE, null, null, ex);
		}
		return null;
	}

	/**
	 * An answer was received, unless the communication failed.
	 */
	@Override
	protected boolean isUnreadable(Throwable cause) {
		return !hasIOCause(cause);
	}

	private static boolean hasIOCause(Throwable ex) {
		return ExceptionUtil.getCauseChain(ex).stream().anyMatch(IOException.class::isInstance);
	}

	/**
	 * An HTTP status comes from the web server, not from the XML-RPC interface, which answers with a
	 * {@link Fault}.
	 */
	@Override
	public TopLogicException refusal(RequestFailure failure, String place) {
		if (failure instanceof Fault || failure.status() == RequestFailure.NO_RESPONSE || isAuthentication(failure)) {
			return super.refusal(failure, place);
		}
		return new TopLogicException(
			I18NConstants.ERROR_HTTP_STATUS__TRACKER_STATUS.fill(url(), Integer.valueOf(failure.status())));
	}

	/**
	 * Calls the same method for each of the given parameter lists in one request.
	 *
	 * @return For each call its answer, or the {@link Fault} it failed with.
	 */
	List<Object> multicall(String method, List<Object[]> params) throws Fault {
		if (params.isEmpty()) {
			return List.of();
		}
		List<Object> calls = new ArrayList<>();
		for (Object[] call : params) {
			Map<String, Object> entry = new LinkedHashMap<>();
			entry.put(MULTICALL_METHOD, method);
			entry.put(MULTICALL_PARAMS, call);
			calls.add(entry);
		}
		Object[] answers = array(invoke(MULTICALL, new Object[] { calls.toArray() }));
		List<Object> result = new ArrayList<>();
		for (Object answer : answers) {
			if (answer instanceof Map<?, ?> fault) {
				Object code = fault.get(FAULT_CODE);
				result.add(new Fault(code instanceof Integer i ? i.intValue() : 0, String.valueOf(fault.get(FAULT_STRING))));
			} else {
				Object[] single = array(answer);
				if (single.length != 1) {
					throw unexpected(MULTICALL);
				}
				result.add(single[0]);
			}
		}
		return result;
	}

	/**
	 * The given answer as array.
	 *
	 * @throws TopLogicException
	 *         If it is none.
	 */
	Object[] array(Object answer) {
		if (answer instanceof Object[] array) {
			return array;
		}
		throw unexpected(String.valueOf(answer));
	}

	/**
	 * The refusal of an answer that is not what the interface of TracXMLRPC answers.
	 */
	TopLogicException unexpected(String detail) {
		return new TopLogicException(
			com.top_logic.tracker.I18NConstants.ERROR_UNEXPECTED_ANSWER__TRACKER_PROBLEM.fill(url(), detail));
	}

	private static String nonNull(String value) {
		return value == null ? "" : value;
	}

	/**
	 * A fault the Trac answered a call with; its {@link #status()} is the fault code, e.g.
	 * {@link TracClient#FAULT_NOT_FOUND}.
	 */
	static final class Fault extends RequestFailure {

		Fault(int code, String message) {
			super(code, message, null, null);
		}

		/**
		 * The message of the Trac.
		 */
		@Override
		public String getMessage() {
			return body();
		}
	}

}
