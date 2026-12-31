/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.util.TLContext;

/**
 * TL-Script functions that describe the sign-in of the logged-in person at services outside of the
 * application, for the settings of the person under "Connected applications".
 *
 * <p>
 * They only read: which services there are, how a person signs in there and what the person has to
 * know for it. None of them takes or returns credentials, and none of them starts or completes a
 * sign-in. A script runs as the person, also the script of an agent, so a function that stored a
 * sign-in would let an agent store the credentials of an account of its choice for the person. The
 * dialog of the settings signs in through the {@link ServiceSignInWithCredentialsAction} and the
 * {@link ServiceSignInWithOAuthAction} instead.
 * </p>
 */
@ScriptPrefix("serviceSignIn")
public class ServiceSignInFunctions extends TLScriptFunctions {

	/**
	 * Whether the application has a service at which a person signs in with an account of their own.
	 *
	 * <p>
	 * Example: <code>serviceSignInAvailable()</code>
	 * </p>
	 *
	 * @return Whether a person can sign in at a service here, now or later.
	 */
	@Label("Whether there are services to sign in to")
	@SideEffectFree
	public static boolean available() {
		ServiceSignInService signIns = signIns();
		return signIns != null && !signIns.getServices().isEmpty();
	}

	/**
	 * The services at which the logged-in person can sign in now: those that take several accounts of
	 * a person, and those at which the person has no usable sign-in.
	 *
	 * <p>
	 * Example: <code>serviceSignInServices()</code>
	 * </p>
	 *
	 * @return The names of the services as configured.
	 *
	 * @see ServiceSignInService#getLabel(String)
	 */
	@Label("Services to sign in to")
	@SideEffectFree
	public static List<String> services() {
		ServiceSignInService signIns = signIns();
		Person person = TLContext.currentUser();
		if (signIns == null || person == null) {
			return List.of();
		}
		List<String> result = new ArrayList<>();
		for (PersonalService service : signIns.getServices()) {
			if (service.multipleAccounts() || !signIns.isSignedIn(person, service)) {
				result.add(service.name());
			}
		}
		return result;
	}

	/**
	 * Whether a person signs in at the given service with a token the service issued to them.
	 *
	 * <p>
	 * Example: <code>serviceSignInTakesToken($service)</code>
	 * </p>
	 *
	 * @param service
	 *        The name of the service as configured.
	 * @return <code>false</code> also for an unknown service.
	 */
	@Label("Whether the sign-in at a service takes a token")
	@SideEffectFree
	public static boolean takesToken(String service) {
		return ServiceSignInService.getSignInMethod(find(service)) == SignInMethod.TOKEN;
	}

	/**
	 * Whether a person signs in at the given service with the name of the account there and its
	 * password.
	 *
	 * <p>
	 * Example: <code>serviceSignInTakesPassword($service)</code>
	 * </p>
	 *
	 * @param service
	 *        The name of the service as configured.
	 * @return <code>false</code> also for an unknown service.
	 */
	@Label("Whether the sign-in at a service takes a password")
	@SideEffectFree
	public static boolean takesPassword(String service) {
		return ServiceSignInService.getSignInMethod(find(service)) == SignInMethod.PASSWORD;
	}

	/**
	 * Whether a person can use an account at the given service other than the one the person signs in
	 * with, e.g. the mailbox of a team.
	 *
	 * <p>
	 * Example: <code>serviceSignInTakesSharedAccount($service)</code>
	 * </p>
	 *
	 * @param service
	 *        The name of the service as configured.
	 * @return <code>false</code> also for an unknown service.
	 */
	@Label("Whether the sign-in at a service can name a shared account")
	@SideEffectFree
	public static boolean takesSharedAccount(String service) {
		PersonalService found = find(service);
		return found != null && found.multipleAccounts() && found.sharedAccounts();
	}

	/**
	 * Whether a person can sign in with several accounts at the given service, and therefore names
	 * the account.
	 *
	 * <p>
	 * Example: <code>serviceSignInTakesAccount($service)</code>
	 * </p>
	 *
	 * @param service
	 *        The name of the service as configured.
	 * @return <code>false</code> also for an unknown service.
	 */
	@Label("Whether the sign-in at a service names the account")
	@SideEffectFree
	public static boolean takesAccount(String service) {
		PersonalService found = find(service);
		return found != null && found.multipleAccounts();
	}

	/**
	 * What a person has to know to sign in at the given service, e.g. where to get a token.
	 *
	 * <p>
	 * Example: <code>serviceSignInHint($service)</code>
	 * </p>
	 *
	 * @param service
	 *        The name of the service as configured.
	 * @return The hint of the sign-in of the service, <code>null</code> if it has none.
	 */
	@Label("Hint for the sign-in at a service")
	@SideEffectFree
	public static ResKey hint(String service) {
		return ServiceSignInService.getHint(find(service));
	}

	/** The service with the given name, <code>null</code> if there is none. */
	private static PersonalService find(String name) {
		ServiceSignInService signIns = signIns();
		return signIns == null || name == null ? null : signIns.getService(name);
	}

	/**
	 * The running {@link ServiceSignInService}, <code>null</code> if there is none.
	 */
	static ServiceSignInService signIns() {
		return ServiceSignInService.Module.INSTANCE.isActive() ? ServiceSignInService.getInstance() : null;
	}

}
