/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent.approval;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.LinkedHashMap;
import java.util.Map;

import com.top_logic.basic.util.ResKey;

/**
 * A question of an MCP server to the person of a run, asked while the server handles a call.
 *
 * <p>
 * The server asks either with a {@link #getForm() form}, or for a visit of the person to a
 * {@link #getUrl() web page}. All its texts are untrusted.
 * </p>
 *
 * <p>
 * Only the browser of the person answers, through {@link #accept(Map)} or {@link #decline()} while
 * it ends the request at its {@link UserInteractionStore}. The
 * {@link InteractionAnswer#response() response} of the ended request says how the person decided,
 * never what the person entered. Neither does {@link #toString()}. A request that ends in any other
 * way, e.g. with a text, counts as cancelled.
 * </p>
 *
 * @see UserInteractionStore#createElicitation(ElicitationRequest, String)
 */
public final class ElicitationRequest {

	/** The {@link InteractionAnswer#response() response} of a question the person answered. */
	public static final String ACCEPTED = "accepted";

	/** The {@link InteractionAnswer#response() response} of a question the person declined. */
	public static final String DECLINED = "declined";

	private static final String HTTPS = "https";

	private static final String HTTP = "http";

	private static final String LOCALHOST = "localhost";

	private final String _server;

	private final ResKey _label;

	private final String _message;

	private final ElicitationForm _form;

	private final String _url;

	private String _response;

	private Map<String, Object> _content;

	private ElicitationRequest(String server, ResKey label, String message, ElicitationForm form, String url) {
		_server = server;
		_label = label;
		_message = message == null ? "" : message;
		_form = form;
		_url = url;
	}

	/**
	 * A question the person answers in a form.
	 *
	 * @param server
	 *        The name of the server as configured.
	 * @param label
	 *        What the person calls the server.
	 * @param message
	 *        The question, in the words of the server.
	 */
	public static ElicitationRequest form(String server, ResKey label, String message, ElicitationForm form) {
		return new ElicitationRequest(server, label, message, form, null);
	}

	/**
	 * A question for which the person visits a web page.
	 *
	 * @param url
	 *        The address of the page, see {@link #isAllowedAddress(String)}.
	 * @throws IllegalArgumentException
	 *         If the address is not allowed.
	 *
	 * @see #form(String, ResKey, String, ElicitationForm)
	 */
	public static ElicitationRequest url(String server, ResKey label, String message, String url) {
		if (!isAllowedAddress(url)) {
			throw new IllegalArgumentException("The address is not allowed.");
		}
		return new ElicitationRequest(server, label, message, null, url);
	}

	/**
	 * Whether a server may send a person to the given address: an <code>https</code> address, or an
	 * <code>http</code> address of <code>localhost</code>.
	 */
	public static boolean isAllowedAddress(String url) {
		if (url == null) {
			return false;
		}
		URI address;
		try {
			address = new URI(url);
		} catch (URISyntaxException ex) {
			return false;
		}
		String host = address.getHost();
		if (host == null) {
			return false;
		}
		return HTTPS.equalsIgnoreCase(address.getScheme())
			|| HTTP.equalsIgnoreCase(address.getScheme()) && LOCALHOST.equalsIgnoreCase(host);
	}

	/** The name of the asking MCP server as configured. */
	public String getServer() {
		return _server;
	}

	/** What the person calls the asking server. */
	public ResKey getLabel() {
		return _label;
	}

	/** The question, in the words of the server. */
	public String getMessage() {
		return _message;
	}

	/** The form to fill in, <code>null</code> for a question that leads to a {@link #getUrl() page}. */
	public ElicitationForm getForm() {
		return _form;
	}

	/** The page the person shall visit, <code>null</code> for a question with a {@link #getForm() form}. */
	public String getUrl() {
		return _url;
	}

	/**
	 * What is wrong with the values the person entered, by the names of the fields; empty if they are
	 * an answer. A question that leads to a page takes no values.
	 */
	public Map<String, ResKey> check(Map<String, ?> values) {
		return _form == null ? Map.of() : _form.read(values, new LinkedHashMap<>());
	}

	/**
	 * Answers the question, called while the request ends.
	 *
	 * @param values
	 *        The values the person entered, by the names of the fields.
	 * @throws IllegalArgumentException
	 *         If the values are no answer, see {@link #check(Map)}.
	 */
	public synchronized void accept(Map<String, ?> values) {
		Map<String, Object> content = null;
		if (_form != null) {
			content = new LinkedHashMap<>();
			Map<String, ResKey> problems = _form.read(values, content);
			if (!problems.isEmpty()) {
				throw new IllegalArgumentException("Invalid values of the fields " + problems.keySet() + ".");
			}
		}
		_content = content;
		_response = ACCEPTED;
	}

	/**
	 * Declines the question, called while the request ends.
	 */
	public synchronized void decline() {
		_content = null;
		_response = DECLINED;
	}

	/**
	 * How the person decided: {@link #ACCEPTED}, {@link #DECLINED}, or <code>null</code> if the person
	 * did neither.
	 */
	public synchronized String getResponse() {
		return _response;
	}

	/**
	 * The values the person entered, in the types the server expects; <code>null</code> before the
	 * person answered and for a question that leads to a page. Only for the answer to the server.
	 */
	public synchronized Map<String, Object> getContent() {
		return _content;
	}

	/**
	 * Without the values the person entered, and without the address, which may be secret.
	 */
	@Override
	public String toString() {
		return "ElicitationRequest[" + _server + "]";
	}

}
