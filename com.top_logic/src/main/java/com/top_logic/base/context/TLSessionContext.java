/*
 * SPDX-FileCopyrightText: 2010 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.context;

import java.util.Locale;
import java.util.Map;

import com.top_logic.basic.IdentifierUtil;
import com.top_logic.basic.SessionContext;
import com.top_logic.basic.SubSessionContext;
import com.top_logic.basic.TLID;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.ContentHandler;
import com.top_logic.layout.ContentHandlersRegistry;
import com.top_logic.util.Resources;

/**
 * Abstraction of a user session.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public interface TLSessionContext extends SessionContext {

	/**
	 * The registry for all top-level {@link ContentHandler}s in this session.
	 */
	ContentHandlersRegistry getHandlersRegistry();

	/**
	 * Returns the {@link TLSubSessionContext} formerly registered under the given Id.
	 */
	TLSubSessionContext getSubSession(String id);

	/**
	 * Returns a copy of the {@link TLSubSessionContext} {@link Map}.
	 * 
	 * @return Never null. A new mutable and resizable {@link Map} copy.
	 */
	Map<String, TLSubSessionContext> getSubSessions();

	/**
	 * Sets the given {@link TLSubSessionContext} if no one is formerly set for the given Id. If
	 * there is one it is not changed.
	 * 
	 * @return The sub session which is finally present under the given id.
	 */
	TLSubSessionContext setIfAbsent(String id, TLSubSessionContext newContext);

	/**
	 * Removes the {@link TLSubSessionContext}, formerly registered under the given Id.
	 */
	void removeSubSession(String id);

	/**
	 * The {@link Person} as authenticated when this session was created.
	 */
	Person getOriginalUser();

	/**
	 * The language the client of this session asks for.
	 *
	 * <p>
	 * It is negotiated from the request that set up this session. A later request can name another
	 * one explicitly, see {@link #setRequestLocale(Locale)}.
	 * </p>
	 *
	 * @return The supported locale of the application best matching the "Accept-Language" header
	 *         of the request, see {@link com.top_logic.mig.html.HTMLUtil#getLocale(jakarta.servlet.http.HttpServletRequest)},
	 *         or the one set later; <code>null</code> if this session was not set up from a request
	 *         and none was set.
	 */
	Locale getRequestLocale();

	/**
	 * Sets the {@link #getRequestLocale() language the client asks for}.
	 *
	 * <p>
	 * Windows created from now on use it, if their user has no own language. An existing window
	 * keeps its {@link TLSubSessionContext#getCurrentLocale() language} until it is set to the
	 * result of {@link #getLocale(Person)}.
	 * </p>
	 *
	 * @param requestLocale
	 *        One of the supported locales of the application.
	 */
	void setRequestLocale(Locale requestLocale);

	/**
	 * The language the given user uses the application in during this session.
	 *
	 * <p>
	 * This is the {@link PersonManager#getAccountLocale(Person) own language} of the user's
	 * account. A user without an own language gets the {@link #getRequestLocale() language the
	 * client asks for}, or the default language of the application, if there is none. The country of
	 * the account, which decides on the formats of numbers and dates, applies in either case.
	 * </p>
	 *
	 * <p>
	 * The anonymous account is shared by all visitors, so neither its language nor its country is the
	 * choice of any of them: the locale of the request applies as it is.
	 * </p>
	 *
	 * @param user
	 *        The user acting in this session, not <code>null</code>.
	 * @return The language for the given user, with the country of the account, if it has one; never
	 *         <code>null</code>.
	 */
	default Locale getLocale(Person user) {
		Locale requestLocale = getRequestLocale();
		if (requestLocale == null) {
			return Resources.findBestLocale(user);
		}
		PersonManager accounts = PersonManager.getManager();
		Locale accountLocale = accounts.getAccountLocale(user);
		if (accountLocale != null) {
			return accountLocale;
		}
		return accounts.isAnonymous(user) ? requestLocale : user.getLocale(requestLocale);
	}

	/**
	 * The {@link SubSessionContext#getContextId()} for a given real account, or <code>null</code>
	 * if none was given.
	 */
	static String contextId(Person person) {
		if (person == null) {
			return null;
		} else {
			TLID internalID = KBUtils.getWrappedObjectName(person);
			return SessionContext.PERSON_ID_PREFIX + IdentifierUtil.toExternalForm(internalID);
		}
	}

}
