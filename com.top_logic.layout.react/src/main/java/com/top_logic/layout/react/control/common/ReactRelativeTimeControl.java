/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.common;

import java.util.Date;
import java.util.Set;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.time.Days;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.mig.html.HTMLFormatter;
import com.top_logic.util.TLContext;

/**
 * A {@link ReactControl} that displays a timestamp as relative time ("5 minutes ago") via the
 * {@code TLRelativeTime} React component.
 *
 * <p>
 * The client formats and periodically refreshes the relative text. Once the timestamp is older than a
 * week, its date is shown instead. The date and the exact timestamp in the tooltip are written here,
 * in the format and the time zone of the user.
 * </p>
 */
public class ReactRelativeTimeControl extends ReactControl {

	private static final String REACT_MODULE = "TLRelativeTime";

	/** State key for the timestamp in epoch milliseconds, or {@code null} for no value. */
	private static final String TIMESTAMP = "timestamp";

	/** State key for the exact timestamp text shown as tooltip. */
	private static final String LABEL = "label";

	/** State key for the text of the date, shown for a timestamp too far away for a relative text. */
	private static final String DATE = "date";

	/** State key for the session locale (language tag) used for the relative text. */
	private static final String LOCALE = "locale";

	/**
	 * Creates a new {@link ReactRelativeTimeControl}.
	 *
	 * @param context
	 *        The {@link ReactContext} for ID allocation and SSE registration.
	 * @param value
	 *        The initial timestamp, or {@code null} for no value.
	 */
	public ReactRelativeTimeControl(ReactContext context, Date value) {
		super(context, null, REACT_MODULE);
		putState(LOCALE, TLContext.getLocale().toLanguageTag());
		setValue(value);
	}

	/** The date repeats what {@link #LABEL} says. */
	@Override
	protected Set<String> scriptingPresentationKeys() {
		return presentationKeys(super.scriptingPresentationKeys(), DATE);
	}

	/**
	 * Updates the displayed timestamp.
	 *
	 * @param value
	 *        The new timestamp, or {@code null} to display nothing.
	 */
	public void setValue(Date value) {
		putState(TIMESTAMP, value == null ? null : Long.valueOf(value.getTime()));
		putState(LABEL, value == null ? null : HTMLFormatter.getInstance().formatDateTime(value));
		putState(DATE, value == null ? null : date(value));
	}

	/** The day the given point in time is on for the user, in the user's format. */
	private static String date(Date value) {
		// The date format writes a day the way it is stored, in the time zone of the system.
		return HTMLFormatter.getInstance().formatDate(Days.toDay(value, ThreadContext.getTimeZone()));
	}

}
