/*
 * SPDX-FileCopyrightText: 2016 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.reporting.flex.chart.config.util;

import java.util.Comparator;

import com.top_logic.basic.col.ComparableComparator;
import com.top_logic.reporting.flex.chart.config.util.ToStringText.NotSetText;

/**
 * {@link Comparator} of partition keys handling {@link NotSetText} especially (sorting it to the
 * end).
 * 
 * <p>
 * Other keys are compared by {@link ComparableComparator}, so that objects are ordered in their
 * default order.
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
			} else {
				// Key values can be null (e.g. usage of TreeAxisTimeSeriesDataSetBuilder and
				// enabled shortening of available options).
				return ComparableComparator.INSTANCE.compare(o1, o2);
			}
		}
	}

}
