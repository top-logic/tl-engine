/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.boundsec.manager;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.TestCase;

/**
 * Test for the allocation of the numbers of role rules in {@link RoleRuleNumbers}.
 */
@SuppressWarnings("javadoc")
public class TestRoleRuleNumbers extends TestCase {

	public void testSmallestFreeNumber() {
		RoleRuleNumbers numbers = RoleRuleNumbers.NONE.withNumbers(List.of("a", "b", "c"));
		assertEquals(0, number(numbers, "a"));
		assertEquals(1, number(numbers, "b"));
		assertEquals(2, number(numbers, "c"));

		RoleRuleNumbers withoutB = numbers.withChanges(Map.of(), List.of("b"));
		assertNull(withoutB.getEntry("b"));

		RoleRuleNumbers withD = withoutB.withNumbers(List.of("a", "c", "d"));
		assertEquals("Smallest free number is used.", 1, number(withD, "d"));
		assertEquals(0, number(withD, "a"));
		assertEquals(2, number(withD, "c"));
	}

	public void testNoReuseBeforeRemoval() {
		RoleRuleNumbers numbers = RoleRuleNumbers.NONE.withNumbers(List.of("a", "b", "c"));

		// Rule "b" is no longer loaded, but its entries are not yet deleted.
		RoleRuleNumbers withD = numbers.withNumbers(List.of("a", "c", "d"));
		assertEquals("Number of a rule whose entries are not deleted is reused.", 3, number(withD, "d"));
		assertEquals(1, number(withD, "b"));
	}

	public void testKeepsNumbersAndHashes() {
		RoleRuleNumbers numbers = RoleRuleNumbers.NONE.withNumbers(List.of("a", "b"));
		assertSame(numbers, numbers.withNumbers(List.of("b", "a")));

		RoleRuleNumbers changed = numbers.withChanges(Map.of("a", "hashA"), List.of());
		assertEquals("hashA", changed.getEntry("a").hash());
		assertNull(changed.getEntry("b").hash());
		assertEquals(number(numbers, "a"), number(changed, "a"));

		RoleRuleNumbers rebuilt = changed.afterRebuild(Map.of("b", "hashB"));
		assertTrue(rebuilt.isStorageConsistent());
		assertNull("Rule without entries after the rebuild.", rebuilt.getEntry("a").hash());
		assertEquals("hashB", rebuilt.getEntry("b").hash());
		assertFalse(rebuilt.inconsistent().isStorageConsistent());
	}

	public void testOverflow() {
		List<String> ids = new ArrayList<>();
		for (int n = 0; n <= RoleRuleNumbers.MAX_NUMBER; n++) {
			ids.add("rule" + n);
		}
		RoleRuleNumbers full = RoleRuleNumbers.NONE.withNumbers(ids);
		assertEquals(RoleRuleNumbers.MAX_NUMBER, number(full, "rule" + RoleRuleNumbers.MAX_NUMBER));

		try {
			full.withNumbers(List.of("additional"));
			fail("No error when all numbers are taken.");
		} catch (IllegalStateException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("'additional'"));
			assertTrue(ex.getMessage(), ex.getMessage().contains("No number left"));
		}

		// After a rule was removed, its number is free again.
		RoleRuleNumbers withoutOne = full.withChanges(Map.of(), List.of("rule17"));
		assertEquals(17, number(withoutOne.withNumbers(List.of("additional")), "additional"));
	}

	private static int number(RoleRuleNumbers numbers, String ruleId) {
		return numbers.getEntry(ruleId).number();
	}

}
