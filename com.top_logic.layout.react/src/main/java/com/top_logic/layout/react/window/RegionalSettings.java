/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.window;

import java.util.Locale;
import java.util.TimeZone;

import com.top_logic.base.context.TLSessionContext;
import com.top_logic.basic.SubSessionContext;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * The settings of a user that decide how a window presents texts, numbers and dates.
 *
 * <p>
 * A window resolves them when it creates its controls, so a window displayed with other settings has
 * to be built anew.
 * </p>
 *
 * @param locale
 *        The language together with the country, whose formats numbers and dates are written in.
 * @param timeZone
 *        The time zone points in time are displayed in.
 *
 * @see ReactWindowRegistry#applyRegionalSettings(TLSessionContext, Person)
 */
public record RegionalSettings(Locale locale, TimeZone timeZone) {

	/**
	 * The settings the given window displays its page with.
	 */
	public static RegionalSettings of(SubSessionContext window) {
		return new RegionalSettings(window.getCurrentLocale(), window.getCurrentTimeZone());
	}

	/**
	 * The settings the given user has in the given session.
	 */
	public static RegionalSettings of(TLSessionContext session, Person user) {
		return new RegionalSettings(session.getLocale(user), user.getTimeZone());
	}

	/**
	 * Lets the given window display with these settings what it creates from now on.
	 */
	public void applyTo(SubSessionContext window) {
		window.setCurrentLocale(locale);
		window.setCurrentTimeZone(timeZone);
	}

}
