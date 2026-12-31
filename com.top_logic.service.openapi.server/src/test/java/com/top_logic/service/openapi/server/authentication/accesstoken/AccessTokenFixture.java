/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.authentication.accesstoken;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import jakarta.servlet.http.HttpServletRequest;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.util.ElementWebTestSetup;

import com.top_logic.base.accesscontrol.AuthorizationUtil;
import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ComputationEx2;
import com.top_logic.element.accesstoken.AccessToken;
import com.top_logic.element.accesstoken.AccessTokenPermissions;
import com.top_logic.element.accesstoken.AccessTokens;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;

/**
 * Personal access tokens of the root account and requests presenting them, for the tests of the
 * access token authentications.
 *
 * <p>
 * The permissions <code>my-endpoint:submit</code>, <code>my-endpoint:admin</code> (implying the
 * former) and <code>other:read</code> are contributed by the test configuration
 * <code>tl-service-openapi-server.test.config.xml</code>.
 * </p>
 */
public final class AccessTokenFixture {

	public static final String SUBMIT = "my-endpoint:submit";

	/** Implies {@link #SUBMIT}. */
	static final String ADMIN = "my-endpoint:admin";

	static final String OTHER_READ = "other:read";

	public static final String MY_ENDPOINT = "my-endpoint:";

	static final String OTHER = "other:";

	static final String PATH = "/my-endpoint";

	private final List<AccessToken> _created = new ArrayList<>();

	/**
	 * Creates a token of the root account with the given permission.
	 *
	 * @return The token as a client presents it.
	 */
	public String create(String permission) {
		AccessTokens.Created created =
			inSystemContext(() -> AccessTokens.create(root(), permission, null, List.of(permission), null));
		_created.add(created.token());
		return created.plain();
	}

	/**
	 * Lets the given token expire.
	 */
	public static void expire(String plain) {
		update(plain, token -> token.setExpiresAt(Date.from(Instant.now().minusSeconds(60))));
	}

	/** Sets the time of the last use of the given token. */
	public static void setLastUsed(String plain, Date value) {
		update(plain, token -> token.setLastUsed(value));
	}

	/** The time of the last use of the given token, <code>null</code> if it was never used. */
	public static Date lastUsed(String plain) {
		return inSystemContext(() -> {
			HistoryUtils.updateSessionRevision();
			return AccessTokens.find(plain).getLastUsed();
		});
	}

	private static void update(String plain, Consumer<AccessToken> change) {
		inSystemContext(() -> {
			try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
				change.accept(AccessTokens.find(plain));
				tx.commit();
			}
			return null;
		});
	}

	/**
	 * Revokes all tokens {@link #create(String) created}.
	 */
	public void revokeAll() {
		inSystemContext(() -> {
			for (AccessToken token : _created) {
				if (token.tValid()) {
					AccessTokens.revoke(token);
				}
			}
			return null;
		});
		_created.clear();
	}

	/** The owner of the tokens, looked up outside a request. */
	public static Person owner() {
		return inSystemContext(() -> root());
	}

	/** The login name of the {@link #owner()}. */
	static String ownerName() {
		return inSystemContext(() -> root().getName());
	}

	private static Person root() {
		return PersonManager.getManager().getRoot();
	}

	/**
	 * Runs the given computation in a system interaction.
	 */
	static <T, E extends Throwable> T inSystemContext(ComputationEx2<T, E, RuntimeException> computation) throws E {
		return ThreadContext.inSystemContext(AccessTokenFixture.class, computation);
	}

	/**
	 * A request carrying the given value in the header
	 * {@link AuthorizationUtil#AUTHORIZATION_HEADER_NAME}, or no such header for <code>null</code>.
	 */
	static HttpServletRequest request(String authorization) {
		Map<String, Object> attributes = new HashMap<>();
		return (HttpServletRequest) Proxy.newProxyInstance(AccessTokenFixture.class.getClassLoader(),
			new Class<?>[] { HttpServletRequest.class },
			(proxy, method, args) -> switch (method.getName()) {
				case "getHeader" -> AuthorizationUtil.AUTHORIZATION_HEADER_NAME.equalsIgnoreCase((String) args[0])
					? authorization : null;
				case "getAttribute" -> attributes.get(args[0]);
				case "setAttribute" -> attributes.put((String) args[0], args[1]);
				case "removeAttribute" -> attributes.remove(args[0]);
				default -> throw new UnsupportedOperationException(method.getName());
			});
	}

	/**
	 * The setup of a test of personal access tokens: a knowledge base with the token model and the
	 * permissions.
	 *
	 * @param additional
	 *        Further services the test needs.
	 */
	public static Test suite(Class<? extends TestCase> testClass, BasicRuntimeModule<?>... additional) {
		List<BasicRuntimeModule<?>> modules = new ArrayList<>(List.of(TLSecurityDeviceManager.Module.INSTANCE,
			PersonManager.Module.INSTANCE, AccessTokenPermissions.Module.INSTANCE));
		modules.addAll(List.of(additional));
		Test suite =
			ServiceTestSetup.createSetup(new TestSuite(testClass), modules.toArray(BasicRuntimeModule[]::new));
		return ElementWebTestSetup.createElementWebTestSetup(suite);
	}

}
