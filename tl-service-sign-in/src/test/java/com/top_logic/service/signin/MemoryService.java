/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * A service of a test that runs in memory: it accepts the credentials the test names and records
 * who was disconnected.
 */
class MemoryService implements PersonalService {

	private final String _name;

	private final SignIn<?> _signIn;

	private final boolean _multipleAccounts;

	private String _address;

	/** The access tokens the service accepts. */
	final Set<String> _accepted = new HashSet<>();

	/** Whether the service gives no answer. */
	boolean _unavailable;

	/** The accounts for which the service was asked. */
	final List<String> _checked = new ArrayList<>();

	/** The accounts that were disconnected. */
	final List<String> _disconnected = new ArrayList<>();

	/**
	 * Creates a {@link MemoryService}.
	 *
	 * @param signIn
	 *        The XML of the sign-in.
	 */
	MemoryService(String name, boolean multipleAccounts, String signIn) throws ConfigurationException {
		_name = name;
		_address = "https://" + name + ".example.com/";
		_multipleAccounts = multipleAccounts;
		_signIn = parse(signIn);
	}

	private static SignIn<?> parse(String signIn) throws ConfigurationException {
		SignIn.Config<?> config = (SignIn.Config<?>) TypedConfiguration.parse(CharacterContents.newContent(signIn));
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
	}

	/** The XML of a sign-in with a token and the given label. */
	static String tokenSignIn(String label) {
		return "<sign-in xmlns:config='http://www.top-logic.com/ns/config/6.0' config:interface='"
			+ TokenSignIn.Config.class.getName() + "'"
			+ (label == null ? "/>" : "><label><en>" + label + "</en><de>" + label + "</de></label></sign-in>");
	}

	/** The XML of a sign-in with OAuth at the given authorization server. */
	static String oauthSignIn(String clientId, String issuer) {
		return "<sign-in xmlns:config='http://www.top-logic.com/ns/config/6.0' config:interface='"
			+ OAuthSignIn.Config.class.getName() + "' client-id='" + clientId + "' issuer='" + issuer
			+ "' scope='read'/>";
	}

	/** Moves the service to another address. */
	void setAddress(String address) {
		_address = address;
	}

	@Override
	public String name() {
		return _name;
	}

	@Override
	public SignIn<?> signIn() {
		return _signIn;
	}

	@Override
	public ResKey kind() {
		return ResKey.text("Memory service");
	}

	@Override
	public String address() {
		return _address;
	}

	@Override
	public boolean multipleAccounts() {
		return _multipleAccounts;
	}

	@Override
	public SignInCheck check(Person person, String account, SignInCredentials credentials) {
		_checked.add(account);
		if (_unavailable) {
			return SignInCheck.FAILED;
		}
		return _accepted.contains(credentials.accessToken()) ? SignInCheck.ACCEPTED : SignInCheck.REJECTED;
	}

	@Override
	public void disconnect(Person person, String account) {
		_disconnected.add(account);
	}

}
