/*
 * SPDX-FileCopyrightText: 2016 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.reporting.flex.chart.config.util;

import java.util.Comparator;

import com.top_logic.basic.col.ComparableComparator;
import com.top_logic.knowledge.wrap.list.FastListElement;
import com.top_logic.knowledge.wrap.list.FastListElementComparator;
import com.top_logic.reporting.flex.chart.config.util.ToStringText.NotSetText;
import com.top_logic.util.TLCollator;

/**
 * {@link Comparator} of partition keys handling {@link NotSetText} especially (sorting it to the
 * end).
 * 
 * <p>
 * Two classifiers are compared by {@link FastListElementComparator}, two texts in the language of the
 * current user by {@link TLCollator}, other keys by {@link ComparableComparator}.
 * </p>
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class KeyCompare implements Comparator<Object> {

	/**
	 * Singleton {@link KeyCompare} instance.
	 */
	public static final KeyCompare INSTANCE = new KeyCompare();

	private KeyCompare() {
		// Singleton constructor.
	}

	@Override
	public int compare(Object o1, Object o2) {
		if (o1 instanceof NotSetText notSet1) {
			if (o2 instanceof NotSetText notSet2) {
				return notSet1.compareTo(notSet2);
			} else {
				return 1;
			}
		} else {
			if (o2 instanceof NotSetText) {
				return -1;
			} else if (o1 instanceof FastListElement classifier1 && o2 instanceof FastListElement classifier2) {
				return new FastListElementComparator(TLCollator.current()).compare(classifier1, classifier2);
			} else if (o1 instanceof String text1 && o2 instanceof String text2) {
				return TLCollator.current().compare(text1, text2);
			} else {
				// Key values can be null (e.g. usage of TreeAxisTimeSeriesDataSetBuilder and
				// enabled shortening of available options).
				return ComparableComparator.INSTANCE.compare(o1, o2);
			}
		}
	}

}
