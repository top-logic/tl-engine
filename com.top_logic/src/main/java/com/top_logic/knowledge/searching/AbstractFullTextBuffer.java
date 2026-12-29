/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.searching;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

import com.top_logic.basic.time.TimeZones;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.mig.html.HTMLFormatter;

/**
 * Base functionality of a {@link FullTextBuBuffer}.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public abstract class AbstractFullTextBuffer implements FullTextBuBuffer {

	@Override
	public void genericAddLabel(Object value) {
		if (value instanceof Number number) {
			addNumber(number);
			return;
		}
		String label = MetaLabelProvider.INSTANCE.getLabel(value);
		if (label != null) {
			add(label);
		}
	}

	/**
	 * Adds the given number without grouping and in the number format of every supported language.
	 */
	private void addNumber(Number value) {
		Set<String> formats = new LinkedHashSet<>();
		for (Locale locale : ResourcesModule.getInstance().getSupportedLocales()) {
			formats.add(HTMLFormatter.getInstance(locale).formatNumber(value));
		}
		String plain = plainNumber(value);
		formats.remove(plain);
		addSpellings(plain, formats);
	}

	/**
	 * The digits of the given number without grouping, exponent and trailing zeros of the fraction.
	 */
	private static String plainNumber(Number value) {
		String text = value.toString();
		try {
			return new BigDecimal(text).stripTrailingZeros().toPlainString();
		} catch (NumberFormatException ex) {
			// Not a finite decimal number, e.g. Double.NaN.
			return text;
		}
	}

	@Override
	public void add(Date value) {
		ResourcesModule resources = ResourcesModule.getInstance();
		String main = formatDate(value, resources.getDefaultLocale());
		Set<String> formats = new LinkedHashSet<>();
		for (Locale locale : resources.getSupportedLocales()) {
			formats.add(formatDate(value, locale));
		}
		formats.remove(main);
		addSpellings(main, formats);
	}

	private static String formatDate(Date value, Locale locale) {
		return HTMLFormatter.getInstance(TimeZones.defaultUserTimeZone(), locale).formatDate(value);
	}

	/**
	 * Adds a single value that can be written in several ways.
	 *
	 * <p>
	 * All spellings become part of the full text. A buffer whose text is also displayed overrides this method to
	 * display only the main spelling.
	 * </p>
	 *
	 * @param main
	 *        The spelling that represents the value.
	 * @param others
	 *        The other spellings the value is found by, without the main one.
	 */
	protected void addSpellings(String main, Collection<String> others) {
		add(main);
		others.forEach(this::add);
	}

	@Override
	public void add(ResKey key) {
		ResourcesModule resources = ResourcesModule.getInstance();
		for (Locale language : resources.getSupportedLocales()) {
			add(resources.getBundle(language).getString(key));
		}
	}

}
