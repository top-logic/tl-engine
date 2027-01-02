/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.metrics;

import java.text.NumberFormat;
import java.util.Locale;

import com.top_logic.basic.config.ExternallyNamed;
import com.top_logic.util.Resources;

/**
 * How the values of a metric are displayed.
 */
public enum MetricDisplay implements ExternallyNamed {

	/** A plain number. */
	NUMBER("number") {
		@Override
		protected String format(double value, Locale locale) {
			return number(locale, 2).format(value);
		}
	},

	/** A ratio, where <code>1</code> is displayed as 100 %. */
	PERCENT("percent") {
		@Override
		protected String format(double value, Locale locale) {
			NumberFormat format = NumberFormat.getPercentInstance(locale);
			format.setMaximumFractionDigits(1);
			return format.format(value);
		}
	},

	/** A number of bytes. */
	BYTES("bytes") {
		@Override
		protected String format(double value, Locale locale) {
			return number(locale, 0).format(value / BYTES_PER_MEGABYTE) + " MB";
		}
	},

	/** A duration in seconds. */
	SECONDS("seconds") {
		@Override
		protected String format(double value, Locale locale) {
			return number(locale, 3).format(value) + " s";
		}
	};

	private static final double BYTES_PER_MEGABYTE = 1024 * 1024;

	private final String _externalName;

	MetricDisplay(String externalName) {
		_externalName = externalName;
	}

	@Override
	public String getExternalName() {
		return _externalName;
	}

	/**
	 * The text for the given value in the language of the current user.
	 */
	public String format(double value) {
		return format(value, Resources.getInstance().getLocale());
	}

	/**
	 * Implementation of {@link #format(double)}.
	 */
	protected abstract String format(double value, Locale locale);

	private static NumberFormat number(Locale locale, int fractionDigits) {
		NumberFormat format = NumberFormat.getNumberInstance(locale);
		format.setMaximumFractionDigits(fractionDigits);
		return format;
	}

}
