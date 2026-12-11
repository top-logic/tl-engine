/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration.model.refactor;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import junit.framework.TestCase;

import com.top_logic.element.model.migration.model.refactor.LinkRedirection.Link;
import com.top_logic.element.model.migration.model.refactor.LinkRedirection.Update;
import com.top_logic.element.model.migration.model.refactor.MergeDuplicateObjectsProcessor.StoredObject;

/**
 * Test case for {@link LinkRedirection} and the choice of the surviving object of
 * {@link MergeDuplicateObjectsProcessor}.
 */
public class TestLinkRedirection extends TestCase {

	private static final long CURRENT = Long.MAX_VALUE;

	private static final long TRUNK = 1;

	private static final long SURVIVOR = 100;

	private static final long DUPLICATE = 200;

	private static final long OTHER_DUPLICATE = 300;

	private static final long REFERENCE = 7;

	private static final long OTHER_REFERENCE = 8;

	private static final long OWNER = 1;

	private static final long OTHER_OWNER = 2;

	private static final Set<Long> NO_BAGS = Set.of();

	/**
	 * A link to a duplicate of an owner that does not reference the survivor is redirected in its
	 * whole range.
	 */
	public void testRedirect() {
		Link link = link(10, 5, CURRENT, OWNER, REFERENCE, DUPLICATE);

		LinkRedirection plan = LinkRedirection.plan(List.of(link), SURVIVOR, NO_BAGS);

		assertEquals(List.of(), plan.getDeletions());
		assertEquals(List.of(new Update(link, 5)), plan.getUpdates());
	}

	/**
	 * A link to the survivor alone stays untouched.
	 */
	public void testSurvivorOnly() {
		Link link = link(10, 5, CURRENT, OWNER, REFERENCE, SURVIVOR);

		LinkRedirection plan = LinkRedirection.plan(List.of(link), SURVIVOR, NO_BAGS);

		assertEquals(List.of(), plan.getDeletions());
		assertEquals(List.of(), plan.getUpdates());
	}

	/**
	 * An owner referencing the survivor and a duplicate references the survivor once: the link to
	 * the duplicate that is covered by the link to the survivor is deleted.
	 */
	public void testOwnerOfBoth() {
		Link toSurvivor = link(10, 5, CURRENT, OWNER, REFERENCE, SURVIVOR);
		Link toDuplicate = link(11, 6, CURRENT, OWNER, REFERENCE, DUPLICATE);

		LinkRedirection plan = LinkRedirection.plan(Arrays.asList(toDuplicate, toSurvivor), SURVIVOR, NO_BAGS);

		assertEquals(List.of(toDuplicate), plan.getDeletions());
		assertEquals(List.of(), plan.getUpdates());
	}

	/**
	 * If the link to the duplicate is the older one, it is redirected and the link to the survivor
	 * is deleted.
	 */
	public void testOwnerOfBothDuplicateFirst() {
		Link toDuplicate = link(10, 5, CURRENT, OWNER, REFERENCE, DUPLICATE);
		Link toSurvivor = link(11, 6, CURRENT, OWNER, REFERENCE, SURVIVOR);

		LinkRedirection plan = LinkRedirection.plan(List.of(toSurvivor, toDuplicate), SURVIVOR, NO_BAGS);

		assertEquals(List.of(toSurvivor), plan.getDeletions());
		assertEquals(List.of(new Update(toDuplicate, 5)), plan.getUpdates());
	}

	/**
	 * A link reaching beyond the links before it starts after them.
	 */
	public void testPartialOverlap() {
		Link historic = link(10, 5, 8, OWNER, REFERENCE, SURVIVOR);
		Link current = link(11, 7, CURRENT, OWNER, REFERENCE, DUPLICATE);

		LinkRedirection plan = LinkRedirection.plan(List.of(historic, current), SURVIVOR, NO_BAGS);

		assertEquals(List.of(), plan.getDeletions());
		assertEquals(List.of(new Update(current, 9)), plan.getUpdates());
	}

	/**
	 * Links that follow each other without overlap are redirected only.
	 */
	public void testNoOverlap() {
		Link historic = link(10, 5, 8, OWNER, REFERENCE, DUPLICATE);
		Link current = link(11, 9, CURRENT, OWNER, REFERENCE, SURVIVOR);

		LinkRedirection plan = LinkRedirection.plan(List.of(historic, current), SURVIVOR, NO_BAGS);

		assertEquals(List.of(), plan.getDeletions());
		assertEquals(List.of(new Update(historic, 5)), plan.getUpdates());
	}

	/**
	 * Links of different owners, of different references and to different revisions of the value
	 * are independent of each other.
	 */
	public void testIndependentAssignments() {
		Link survivor = link(10, 5, CURRENT, OWNER, REFERENCE, SURVIVOR);
		Link otherOwner = link(11, 5, CURRENT, OTHER_OWNER, REFERENCE, DUPLICATE);
		Link otherReference = link(12, 5, CURRENT, OWNER, OTHER_REFERENCE, DUPLICATE);
		Link otherRevision = new Link(TRUNK, 13, 5, CURRENT, OWNER, REFERENCE, 4, DUPLICATE);

		LinkRedirection plan =
			LinkRedirection.plan(List.of(survivor, otherOwner, otherReference, otherRevision), SURVIVOR, NO_BAGS);

		assertEquals(List.of(), plan.getDeletions());
		assertEquals(
			Set.of(new Update(otherOwner, 5), new Update(otherReference, 5), new Update(otherRevision, 5)),
			Set.copyOf(plan.getUpdates()));
	}

	/**
	 * The links to several duplicates of one owner are reduced to one link.
	 */
	public void testSeveralDuplicates() {
		Link first = link(10, 5, CURRENT, OWNER, REFERENCE, DUPLICATE);
		Link second = link(11, 6, CURRENT, OWNER, REFERENCE, OTHER_DUPLICATE);

		LinkRedirection plan = LinkRedirection.plan(List.of(first, second), SURVIVOR, NO_BAGS);

		assertEquals(List.of(second), plan.getDeletions());
		assertEquals(List.of(new Update(first, 5)), plan.getUpdates());
	}

	/**
	 * A reference that may hold a value more than once keeps all its links.
	 */
	public void testBag() {
		Link toSurvivor = link(10, 5, CURRENT, OWNER, REFERENCE, SURVIVOR);
		Link toDuplicate = link(11, 6, CURRENT, OWNER, REFERENCE, DUPLICATE);

		LinkRedirection plan = LinkRedirection.plan(List.of(toSurvivor, toDuplicate), SURVIVOR, Set.of(REFERENCE));

		assertEquals(List.of(), plan.getDeletions());
		assertEquals(List.of(new Update(toDuplicate, 6)), plan.getUpdates());
	}

	/**
	 * The object created first survives; among objects created in the same revision the one with
	 * the lowest identifier.
	 */
	public void testByAge() {
		StoredObject young = new StoredObject(TRUNK, 1, 30);
		StoredObject old = new StoredObject(TRUNK, 9, 10);
		StoredObject twin = new StoredObject(TRUNK, 5, 10);

		assertEquals(List.of(twin, old, young), MergeDuplicateObjectsProcessor.byAge(List.of(young, old, twin)));
	}

	private static Link link(long id, long revMin, long revMax, long owner, long attribute, long value) {
		return new Link(TRUNK, id, revMin, revMax, owner, attribute, 0, value);
	}

}
