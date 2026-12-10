/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model.refactor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Plan redirecting the links that point to one of several objects to a single one of them.
 *
 * <p>
 * The rows of a link table store one link each for a range of revisions. After the redirection, an
 * owner that referenced more than one of the objects in the same attribute references the remaining
 * object once: A row whose range is covered by the rows before it is deleted, a row reaching beyond
 * them starts after them.
 * </p>
 *
 * @see MergeDuplicateObjectsProcessor
 */
final class LinkRedirection {

	/**
	 * A row of a link table.
	 *
	 * @param branch
	 *        The branch of the link.
	 * @param id
	 *        The identifier of the link.
	 * @param revMin
	 *        The first revision of the row.
	 * @param revMax
	 *        The last revision of the row.
	 * @param owner
	 *        The identifier of the object holding the value.
	 * @param attribute
	 *        The identifier of the reference the link belongs to, <code>0</code> in a table without
	 *        such column.
	 * @param valueRevision
	 *        The revision in which the value is referenced, <code>0</code> in a table referencing
	 *        current values.
	 * @param value
	 *        The identifier of the referenced object.
	 */
	public record Link(long branch, long id, long revMin, long revMax, long owner, long attribute,
			long valueRevision, long value) {
		// Pure value.
	}

	/**
	 * A row that references the remaining object from the given first revision on.
	 *
	 * @param link
	 *        The row to change.
	 * @param revMin
	 *        The first revision of the changed row.
	 */
	public record Update(Link link, long revMin) {
		// Pure value.
	}

	private static final Comparator<Link> ORDER = Comparator.comparingLong(Link::branch)
		.thenComparingLong(Link::owner)
		.thenComparingLong(Link::attribute)
		.thenComparingLong(Link::valueRevision)
		.thenComparingLong(Link::revMin)
		.thenComparingLong(Link::id);

	private final List<Link> _deletions = new ArrayList<>();

	private final List<Update> _updates = new ArrayList<>();

	private LinkRedirection() {
		// Created by plan(...).
	}

	/**
	 * Plans the redirection of the given links.
	 *
	 * @param links
	 *        All rows of a link table that reference the remaining object or one of the objects
	 *        replaced by it.
	 * @param survivor
	 *        The identifier of the remaining object.
	 * @param bags
	 *        The identifiers of the references that may hold a value more than once. Their links
	 *        are redirected only.
	 */
	public static LinkRedirection plan(Collection<Link> links, long survivor, Set<Long> bags) {
		List<Link> sorted = new ArrayList<>(links);
		sorted.sort(ORDER);

		LinkRedirection result = new LinkRedirection();
		Link last = null;
		long covered = 0;
		for (Link link : sorted) {
			boolean redirect = link.value() != survivor;
			if (bags.contains(Long.valueOf(link.attribute()))) {
				if (redirect) {
					result._updates.add(new Update(link, link.revMin()));
				}
				continue;
			}
			if (last == null || !sameAssignment(last, link) || covered < link.revMin()) {
				if (redirect) {
					result._updates.add(new Update(link, link.revMin()));
				}
				covered = link.revMax();
			} else if (link.revMax() <= covered) {
				result._deletions.add(link);
			} else {
				result._updates.add(new Update(link, covered + 1));
				covered = link.revMax();
			}
			last = link;
		}
		return result;
	}

	private static boolean sameAssignment(Link first, Link second) {
		return first.branch() == second.branch()
			&& first.owner() == second.owner()
			&& first.attribute() == second.attribute()
			&& first.valueRevision() == second.valueRevision();
	}

	/**
	 * The rows to delete. They must be deleted before the {@link #getUpdates() updates} are
	 * applied, since a deleted and a changed row may end in the same revision.
	 */
	public List<Link> getDeletions() {
		return _deletions;
	}

	/**
	 * The rows to change so that they reference the remaining object.
	 */
	public List<Update> getUpdates() {
		return _updates;
	}

}
