/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.signin;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.top_logic.knowledge.wrap.person.Person;

/**
 * The OAuth sign-ins that persons started and whose authorization server has not yet sent the
 * browser back, by their state.
 *
 * <p>
 * The state of a login is random and known only to the browser of the person and the
 * authorization server. It binds the return of the browser to the person, the service, the
 * account and whoever waits for the sign-in. A login is taken out at its return, whatever
 * the outcome, so a state counts once. It expires after {@link #LIFETIME}. A person has at most
 * {@link #MAX_PER_PERSON} open logins; a further one ends the oldest.
 * </p>
 *
 * <p>
 * The logins live in the memory of this node of the application, so the browser must return to
 * the node on which the person started the sign-in, as with every request of a session.
 * </p>
 */
final class OAuthLogins {

	/**
	 * How long a person has for the sign-in at the page of the service.
	 */
	static final Duration LIFETIME = Duration.ofMinutes(10);

	/**
	 * How many logins a person has open at most.
	 */
	static final int MAX_PER_PERSON = 5;

	/**
	 * A login that waits for the return of the browser.
	 *
	 * @param person
	 *        The person who started the sign-in.
	 * @param service
	 *        The name of the service.
	 * @param account
	 *        The account the person named, <code>null</code> for a service without
	 *        {@link PersonalService#multipleAccounts() several accounts}.
	 * @param login
	 *        The login at the authorization server.
	 * @param answer
	 *        Gets the outcome when the browser returned, see
	 *        {@link ServiceSignInService#startOAuthSignIn(Person, String, String, Consumer)};
	 *        <code>null</code> if nobody waits for it.
	 * @param startedAt
	 *        When the sign-in started, in the time of {@link System#nanoTime()}.
	 */
	record Pending(Person person, String service, String account, OAuthSignIn.Login login,
			Consumer<OAuthOutcome> answer, long startedAt) {

		@Override
		public String toString() {
			// Without the state, which belongs to the browser of the person only.
			return "Pending(service=" + service + ")";
		}
	}

	/** The open logins by state, the oldest first. */
	private final Map<String, Pending> _byState = new LinkedHashMap<>();

	/**
	 * Adds a login that waits for the return of the browser.
	 */
	synchronized void add(Pending pending) {
		removeExpired();
		List<String> ofPerson = new ArrayList<>();
		for (Map.Entry<String, Pending> entry : _byState.entrySet()) {
			if (entry.getValue().person().tId().equals(pending.person().tId())) {
				ofPerson.add(entry.getKey());
			}
		}
		for (int index = 0; index <= ofPerson.size() - MAX_PER_PERSON; index++) {
			_byState.remove(ofPerson.get(index));
		}
		_byState.put(pending.login().login().getState(), pending);
	}

	/**
	 * Takes out the login with the given state.
	 *
	 * @return The login, <code>null</code> if no login with this state is open, e.g. because it
	 *         expired or the browser returned already.
	 */
	synchronized Pending take(String state) {
		removeExpired();
		return state == null ? null : _byState.remove(state);
	}

	private void removeExpired() {
		long now = System.nanoTime();
		for (Iterator<Pending> it = _byState.values().iterator(); it.hasNext();) {
			if (now - it.next().startedAt() > LIFETIME.toNanos()) {
				it.remove();
			}
		}
	}

}
