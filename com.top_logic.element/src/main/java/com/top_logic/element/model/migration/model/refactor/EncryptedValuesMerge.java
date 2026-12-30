/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model.refactor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;

import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.encryption.data.EncryptedValuesCodec;

/**
 * Plan for taking over the values of a duplicate that are stored encrypted in a single binary value
 * into the encrypted values of the remaining object.
 *
 * <p>
 * Each change of one of the values creates a {@link Version} of all of them. The remaining object
 * takes over a current value of the duplicate in each attribute in which it has no current value.
 * It has the value from the revision on in which the duplicate got it, at the earliest after the
 * last revision in which it had a value of its own.
 * </p>
 *
 * @see EncryptedValuesCodec
 * @see MergeDuplicateObjectsProcessor
 */
final class EncryptedValuesMerge {

	/**
	 * The encrypted values of an object in a range of revisions.
	 *
	 * @param revMin
	 *        The first revision.
	 * @param revMax
	 *        The last revision, {@link Revision#CURRENT_REV} for the current values.
	 * @param values
	 *        The decrypted values by attribute name.
	 */
	record Version(long revMin, long revMax, Map<String, Object> values) {
		boolean isCurrent() {
			return revMax == Revision.CURRENT_REV;
		}
	}

	private final Collection<String> _attributes;

	private final List<Version> _deletions;

	private final List<Version> _insertions;

	private EncryptedValuesMerge(Collection<String> attributes, List<Version> deletions, List<Version> insertions) {
		_attributes = attributes;
		_deletions = deletions;
		_insertions = insertions;
	}

	/**
	 * Creates the plan.
	 *
	 * @param survivor
	 *        The versions of the remaining object.
	 * @param duplicate
	 *        The versions of the duplicate.
	 * @param lastRevisions
	 *        The last revision in which the remaining object has a value by attribute name, also of
	 *        values that are not stored in the given versions.
	 */
	static EncryptedValuesMerge plan(List<Version> survivor, List<Version> duplicate, Map<?, Long> lastRevisions) {
		Map<String, Long> starts = new TreeMap<>();
		Map<String, Object> added = new HashMap<>();
		List<Version> youngestFirst = new ArrayList<>(duplicate);
		youngestFirst.sort(Comparator.comparingLong(Version::revMax).reversed());
		if (!youngestFirst.isEmpty() && youngestFirst.get(0).isCurrent()) {
			for (Map.Entry<String, Object> entry : youngestFirst.get(0).values().entrySet()) {
				String attribute = entry.getKey();
				Long last = lastRevisions.get(attribute);
				if (last != null && last.longValue() == Revision.CURRENT_REV) {
					continue;
				}
				long start = valueStart(youngestFirst, attribute);
				starts.put(attribute, Long.valueOf(last == null ? start : Math.max(start, last.longValue() + 1)));
				added.put(attribute, entry.getValue());
			}
		}
		if (starts.isEmpty()) {
			return new EncryptedValuesMerge(List.of(), List.of(), List.of());
		}

		long first = starts.values().stream().mapToLong(Long::longValue).min().getAsLong();
		List<Version> deletions = new ArrayList<>();
		List<Version> insertions = new ArrayList<>();
		TreeSet<Long> changes = new TreeSet<>(starts.values());
		for (Version version : survivor) {
			if (version.revMax() < first) {
				continue;
			}
			deletions.add(version);
			if (version.revMin() < first) {
				insertions.add(new Version(version.revMin(), first - 1, version.values()));
			} else {
				changes.add(Long.valueOf(version.revMin()));
			}
			if (!version.isCurrent()) {
				changes.add(Long.valueOf(version.revMax() + 1));
			}
		}
		for (Long change : changes) {
			long revMin = change.longValue();
			Map<String, Object> values = new HashMap<>();
			for (Version version : deletions) {
				if (version.revMin() <= revMin && revMin <= version.revMax()) {
					values.putAll(version.values());
				}
			}
			for (Map.Entry<String, Long> start : starts.entrySet()) {
				if (start.getValue().longValue() <= revMin) {
					values.put(start.getKey(), added.get(start.getKey()));
				}
			}
			Long next = changes.higher(change);
			insertions.add(new Version(revMin, next == null ? Revision.CURRENT_REV : next.longValue() - 1, values));
		}
		return new EncryptedValuesMerge(starts.keySet(), deletions, insertions);
	}

	/**
	 * The revision in which the object got its current value of the given attribute.
	 */
	private static long valueStart(List<Version> youngestFirst, String attribute) {
		Object value = youngestFirst.get(0).values().get(attribute);
		long result = youngestFirst.get(0).revMin();
		for (Version version : youngestFirst.subList(1, youngestFirst.size())) {
			if (version.revMax() != result - 1 || !Objects.equals(value, version.values().get(attribute))) {
				break;
			}
			result = version.revMin();
		}
		return result;
	}

	/**
	 * The attributes whose values the remaining object takes over.
	 */
	Collection<String> getAttributes() {
		return _attributes;
	}

	/**
	 * The versions of the remaining object that are replaced by the {@link #getInsertions()}.
	 */
	List<Version> getDeletions() {
		return _deletions;
	}

	/**
	 * The versions of the remaining object to create after removing the {@link #getDeletions()}.
	 */
	List<Version> getInsertions() {
		return _insertions;
	}

}
