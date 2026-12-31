/*
 * SPDX-FileCopyrightText: 2008 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util;

import static com.top_logic.basic.shared.string.StringServicesShared.*;

import java.text.CollationKey;
import java.text.Collator;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * A null-safe {@link Comparator} ordering texts by the rules of a language, based on a
 * {@link Collator} with the locale of the current {@link TLContext}.
 * 
 * <p>
 * Different texts are never considered equal: texts that the rules of the language do not
 * distinguish (e.g. texts differing only in a control character) are ordered by their character
 * codes. {@code null} is treated like the empty text.
 * </p>
 * 
 * <p>
 * The language is the one of the {@link TLContext} at the time the {@link TLCollator} is obtained.
 * Therefore, an instance must not be kept longer than for a single sort by something that outlives
 * a change of the language or that serves several users. In a thread without a session, or with a
 * session without a locale, it is the {@link Locale#getDefault() default locale} of the virtual
 * machine.
 * </p>
 * 
 * @see #TLCollator()
 * @see #newCachingInstance()
 * @see #current()
 * 
 * @author <a href="mailto:kha@top-logic.com">kha</a>
 */
public final class TLCollator implements Comparator<String> {

	/**
	 * The {@link Collator}s of {@link #current()}, for each thread by language.
	 * 
	 * @implNote Holds only classes of the Java runtime, so that a pooled thread does not keep the
	 *           class loader of a stopped application alive.
	 */
	private static final ThreadLocal<Map<Locale, Collator>> COLLATORS = ThreadLocal.withInitial(HashMap::new);

	private final Collator _baseCollator;

	/**
	 * The {@link CollationKey}s of the texts compared so far, {@code null} if they are not cached.
	 */
	private final Map<String, CollationKey> _keys;

	/**
	 * Create a TLCollator based on the {@link TLContext#getLocale()}
	 */
	public TLCollator() {
		this(Collator.getInstance(TLContext.getLocale()), null);
	}

	private TLCollator(Collator baseCollator, Map<String, CollationKey> keys) {
		_baseCollator = baseCollator;
		_keys = keys;
	}

	/**
	 * A {@link TLCollator} for sorting a list once: it analyzes each text only once, which makes
	 * sorting a long list about ten times faster.
	 * 
	 * <p>
	 * Note: The analyzed texts are cached for the life-time of the instance. Do not keep a reference
	 * to it for a long time to avoid a memory leak, and do not share it between threads.
	 * </p>
	 */
	public static TLCollator newCachingInstance() {
		return new TLCollator(Collator.getInstance(TLContext.getLocale()), new HashMap<>());
	}

	/**
	 * The {@link TLCollator} for comparing two texts now, in the current language of the current
	 * thread.
	 * 
	 * <p>
	 * To be called for each comparison by an order that is kept for a long time or shared between
	 * threads. The underlying {@link Collator} is reused by the thread for each language. The result
	 * must neither be stored nor passed to another thread.
	 * </p>
	 */
	public static TLCollator current() {
		return new TLCollator(COLLATORS.get().computeIfAbsent(TLContext.getLocale(), Collator::getInstance), null);
	}

	/**
	 * Compares the texts by the rules of the language, and by their character codes if these rules do
	 * not distinguish them.
	 * 
	 * @return Zero only for equal texts, where {@code null} equals the empty text.
	 */
	@Override
	public int compare(String o1, String o2) {
		String text1 = nonNull(o1);
		String text2 = nonNull(o2);
		if (text1.equals(text2)) {
			return 0;
		}
		int result = _keys == null
			? _baseCollator.compare(text1, text2)
			: key(text1).compareTo(key(text2));
		return result != 0 ? result : text1.compareTo(text2);
	}

	private CollationKey key(String text) {
		return _keys.computeIfAbsent(text, _baseCollator::getCollationKey);
	}

	@Override
	public int hashCode() {
		return 37 * 3 + _baseCollator.hashCode();
	}

	@Override
	public boolean equals(Object obj) {
		if (this == obj)
			return true;
		if (obj == null)
			return false;
		if (getClass() != obj.getClass())
			return false;
		TLCollator other = (TLCollator) obj;
		if (!_baseCollator.equals(other._baseCollator))
			return false;
		return true;
	}

}
