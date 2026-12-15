/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.docs;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps the {@link DocTree}s loaded from lists of {@link DocSource}s, so that a tree is read only
 * when its files have changed.
 *
 * <p>
 * A tree is checked for changes at most once per check interval, by comparing the
 * {@link DocSource#fingerprint() fingerprints} of its sources with those it was loaded with. An
 * edited file thus shows after the interval, without a restart of the application.
 * </p>
 */
public final class DocTreeCache {

	/** The check interval of {@link #INSTANCE} in milliseconds. */
	public static final long DEFAULT_CHECK_INTERVAL = 2000;

	/** The cache of the application. */
	public static final DocTreeCache INSTANCE = new DocTreeCache(DEFAULT_CHECK_INTERVAL);

	private final long _checkInterval;

	private final Map<List<DocSource>, Entry> _entries = new ConcurrentHashMap<>();

	/**
	 * Creates a {@link DocTreeCache}.
	 *
	 * @param checkInterval
	 *        The time in milliseconds a tree is used without checking its sources for changes.
	 */
	public DocTreeCache(long checkInterval) {
		_checkInterval = checkInterval;
	}

	/**
	 * The tree of the given sources, loaded anew if a file of them has changed since it was
	 * loaded.
	 *
	 * @param sources
	 *        The sources in order of preference, see {@link DocTree#load(List)}.
	 */
	public DocTree get(List<DocSource> sources) {
		return _entries.computeIfAbsent(List.copyOf(sources), Entry::new).get();
	}

	/**
	 * The tree of a list of sources with the fingerprint it was loaded with.
	 */
	private final class Entry {

		private final List<DocSource> _sources;

		private DocTree _tree;

		private long _fingerprint;

		private long _checked;

		Entry(List<DocSource> sources) {
			_sources = sources;
		}

		synchronized DocTree get() {
			long now = System.currentTimeMillis();
			if (_tree != null && now - _checked < _checkInterval) {
				return _tree;
			}
			long fingerprint = fingerprint();
			if (_tree == null || fingerprint != _fingerprint) {
				_tree = DocTree.load(_sources);
				_fingerprint = fingerprint;
			}
			_checked = now;
			return _tree;
		}

		private long fingerprint() {
			long result = 1;
			try {
				for (DocSource source : _sources) {
					result = 31 * result + source.fingerprint();
				}
			} catch (IOException ex) {
				throw new UncheckedIOException(ex);
			}
			return result;
		}

	}

}
