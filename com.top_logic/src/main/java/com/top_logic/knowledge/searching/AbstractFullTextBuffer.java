/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.searching;

import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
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
		Set<String> texts = new LinkedHashSet<>();
		texts.add(value.toString());
		for (Locale locale : ResourcesModule.getInstance().getSupportedLocales()) {
			texts.add(HTMLFormatter.getInstance(locale).formatNumber(value));
		}
		texts.forEach(this::add);
	}

	@Override
	public void add(Date value) {
		List<Locale> locales = ResourcesModule.getInstance().getSupportedLocales();
		for (Locale locale : locales) {
			add(HTMLFormatter.getInstance(TimeZones.defaultUserTimeZone(), locale).formatDate(value));
		}
	}

	@Override
	public void add(ResKey key) {
		ResourcesModule resources = ResourcesModule.getInstance();
		for (Locale language : resources.getSupportedLocales()) {
			add(resources.getBundle(language).getString(key));
		}
	}

}
