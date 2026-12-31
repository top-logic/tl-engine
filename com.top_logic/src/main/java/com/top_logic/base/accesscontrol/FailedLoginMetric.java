/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.accesscontrol;

import java.util.Locale;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Metrics;

/**
 * Metric of the failed logins, by the kind of login that has failed.
 *
 * <p>
 * Every refused attempt to log in is counted once, by the code that refuses it, independent of
 * whether failed logins are logged. Neither a request without any credentials, which is only asked
 * to log in, nor the confirmation of the identity in a running session is a login.
 * </p>
 */
public enum FailedLoginMetric {

	/**
	 * Login with user name and password, also one refused unchecked because of too many attempts.
	 */
	PASSWORD,

	/** Second factor entered after the password. */
	SECOND_FACTOR,

	/** Login with a passkey instead of a password. */
	PASSKEY,

	/** Login by an external system, e.g. the single sign-on of a company. */
	EXTERNAL,

	/**
	 * Request to an interface of the application (e.g. <i>OpenAPI</i>, MCP) with credentials that
	 * are not accepted.
	 */
	API;

	/** Name of the metric with the number of failed logins. */
	public static final String NAME = "tl.logins.failed";

	/** Tag with the kind of the login, see {@link #getTagValue()}. */
	public static final String KIND_TAG = "kind";

	private final String _tagValue;

	private final Counter _counter;

	FailedLoginMetric() {
		_tagValue = name().toLowerCase(Locale.ROOT).replace('_', '-');
		_counter = Counter.builder(FailedLoginMetric.NAME)
			.description("Number of failed logins.")
			.tag(FailedLoginMetric.KIND_TAG, _tagValue)
			.register(Metrics.globalRegistry);
	}

	/**
	 * The value of the {@link #KIND_TAG} for this kind of login.
	 */
	public String getTagValue() {
		return _tagValue;
	}

	/**
	 * Counts a failed login of this kind.
	 */
	public void count() {
		_counter.increment();
	}

	/**
	 * Registers the metric, so that an application without failed logins reports zero instead of no
	 * value.
	 */
	static void register() {
		// Registered by the initialization of this class.
	}

}
