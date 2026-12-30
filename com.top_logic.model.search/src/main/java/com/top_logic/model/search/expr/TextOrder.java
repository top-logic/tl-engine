/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import java.util.Comparator;
import java.util.List;

import com.top_logic.util.TLCollator;

/**
 * How {@link Compare.Cmp} orders two texts.
 */
enum TextOrder implements Comparator<String> {

	/**
	 * By the rules of the current user's language, see {@link TLCollator}: the order of sorted lists.
	 */
	LANGUAGE {
		@Override
		public int compare(String text1, String text2) {
			TLCollator sorting = SORTING.get();
			return (sorting == null ? TLCollator.current() : sorting).compare(text1, text2);
		}
	},

	/**
	 * By character codes: the order of conditions, whose result must not depend on the user.
	 */
	CODE {
		@Override
		public int compare(String text1, String text2) {
			return text1.compareTo(text2);
		}
	};

	/**
	 * The {@link TLCollator} of the innermost {@link #sort(List, Comparator) sort} the current thread
	 * performs, <code>null</code> outside of a sort.
	 */
	private static final ThreadLocal<TLCollator> SORTING = new ThreadLocal<>();

	/**
	 * Sorts the given list in place, comparing texts in {@link #LANGUAGE} order efficiently.
	 * 
	 * <p>
	 * The comparator is a script that compares two texts at a time. During the sort, the texts it
	 * compares are analyzed only once, see {@link TLCollator#newCachingInstance()}.
	 * </p>
	 */
	static <T> void sort(List<T> list, Comparator<? super T> comparator) {
		TLCollator before = SORTING.get();
		SORTING.set(TLCollator.newCachingInstance());
		try {
			list.sort(comparator);
		} finally {
			if (before == null) {
				SORTING.remove();
			} else {
				SORTING.set(before);
			}
		}
	}

}
