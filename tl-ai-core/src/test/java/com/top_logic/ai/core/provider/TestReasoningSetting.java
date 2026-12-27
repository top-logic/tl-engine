/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.List;
import java.util.stream.Collectors;

import junit.framework.TestCase;

import com.top_logic.ai.core.provider.ReasoningSetting.Budget;
import com.top_logic.ai.core.provider.ReasoningSetting.Level;
import com.top_logic.ai.core.provider.ReasoningSetting.Off;
import com.top_logic.ai.core.provider.ReasoningSetting.Unset;
import com.top_logic.ai.core.provider.catalog.ModelInfo;
import com.top_logic.ai.core.provider.catalog.ModelInfo.ReasoningOptions;
import com.top_logic.ai.core.provider.catalog.ModelInfo.TokenBudget;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests what a {@link ReasoningEffort wish} means for models with different options.
 */
public class TestReasoningSetting extends TestCase {

	private static final TokenBudget BUDGET = new TokenBudget(1024, 32000);

	/** The nearest level is used; off only for the wish {@code none}. */
	public void testLevels() {
		ReasoningOptions gap = levels("none", "low", "high", "xhigh");
		assertLevels(gap, "none", "low", "low", "low", "high", "xhigh", "xhigh");
		assertLevels(levels("low", "medium", "high", "xhigh", "max"),
			"low", "low", "low", "medium", "high", "xhigh", "max");
		assertLevels(levels("none", "default", "low"), "none", "low", "low", "low", "low", "low", "low");
		assertLevels(levels("high", "minimal"),
			"minimal", "minimal", "minimal", "high", "high", "high", "high");
	}

	/** At the same distance the lower level is used, whatever the order of the levels. */
	public void testTie() {
		assertEquals("low", level(ReasoningEffort.MEDIUM, levels("high", "low")));
		assertEquals("low", level(ReasoningEffort.MEDIUM, levels("low", "high")));
	}

	/** A level is sent as the catalog spells it. */
	public void testSpelling() {
		assertEquals("High", level(ReasoningEffort.HIGH, levels("High")));
	}

	/** A model with only a switch is switched off, or left to itself. */
	public void testToggle() {
		ReasoningOptions options = new ReasoningOptions(List.of(), true, null);
		assertEquals(new Off(new Unset(ReasoningEffort.NONE)), resolve(ReasoningEffort.NONE, options));
		assertUnsetExceptNone(options);
	}

	/** The switch is used for {@code none} only if there is no level of that name. */
	public void testToggleAndLevels() {
		ReasoningOptions options = new ReasoningOptions(List.of("low", "high"), true, null);
		assertEquals(new Off(new Level(ReasoningEffort.NONE, ReasoningEffort.LOW, "low")), resolve(ReasoningEffort.NONE, options));
		assertEquals("low", level(ReasoningEffort.MINIMAL, options));
		assertEquals("none", level(ReasoningEffort.NONE, new ReasoningOptions(List.of("none", "low"), true, null)));
	}

	/** Where the switch cannot be expressed, the least reasoning applies; other settings stay. */
	public void testWithoutSwitch() {
		ReasoningSetting off = resolve(ReasoningEffort.NONE, new ReasoningOptions(List.of("low", "high"), true, BUDGET));
		assertTrue(off.isOff());
		ReasoningSetting least = off.withoutSwitch("m", "test.");
		assertEquals(new Level(ReasoningEffort.NONE, ReasoningEffort.LOW, "low"), least);
		assertFalse(least.isOff());
		assertSame(least, least.withoutSwitch("m", "test."));
	}

	/** A model without levels gets a budget. */
	public void testBudget() {
		ReasoningOptions options = new ReasoningOptions(List.of(), false, BUDGET);
		assertEquals(1024, tokens(ReasoningEffort.NONE, options, 40_000));
		assertEquals(4000, tokens(ReasoningEffort.MINIMAL, options, 40_000));
		assertEquals(20_000, tokens(ReasoningEffort.MEDIUM, options, 40_000));
		assertEquals(32_000, tokens(ReasoningEffort.MAX, options, 40_000));
		assertEquals(1024, tokens(ReasoningEffort.LOW, options, 2000));
		assertEquals(1999, tokens(ReasoningEffort.MAX, options, 2000));
	}

	/** Without a least budget, {@code none} is no budget at all; a negative bound counts as none. */
	public void testBudgetWithoutMin() {
		for (Integer min : new Integer[] { null, Integer.valueOf(-1) }) {
			ReasoningOptions options = new ReasoningOptions(List.of(), false, new TokenBudget(min, null));
			assertEquals(0, tokens(ReasoningEffort.NONE, options, 40_000));
			assertEquals(39_999, tokens(ReasoningEffort.MAX, options, 40_000));
		}
	}

	/** A switch wins over the least budget, a budget over no setting. */
	public void testToggleAndBudget() {
		ReasoningOptions options = new ReasoningOptions(List.of(), true, BUDGET);
		assertEquals(new Off(new Budget(ReasoningEffort.NONE, 1024, 32000)), resolve(ReasoningEffort.NONE, options));
		assertEquals(new Budget(ReasoningEffort.LOW, 1024, 32000), resolve(ReasoningEffort.LOW, options));
	}

	/** Nothing is set where nothing is offered or known. */
	public void testNothing() {
		for (ReasoningOptions options : new ReasoningOptions[] { null, ReasoningOptions.NONE, levels("default") }) {
			assertEquals(new Unset(ReasoningEffort.NONE), resolve(ReasoningEffort.NONE, options));
			assertUnsetExceptNone(options);
		}
		assertEquals("none", level(ReasoningEffort.NONE, levels("none")));
		assertUnsetExceptNone(levels("none"));
	}

	/** The levels on the scale are offered in its order, and {@code none} where there is a switch. */
	public void testSelectableLevels() {
		assertSelectable("low medium high max", levels("max", "high", "default", "low", "medium"));
		assertSelectable("none low high", levels("none", "low", "high"));
		assertSelectable("none low high", new ReasoningOptions(List.of("low", "high"), true, null));
		assertSelectable("low", new ReasoningOptions(List.of("low"), false, BUDGET));
		assertSelectable("none", new ReasoningOptions(List.of(), true, null));
	}

	/** A budget is offered as levels. */
	public void testSelectableBudget() {
		assertSelectable("low medium high max", new ReasoningOptions(List.of(), false, BUDGET));
		assertSelectable("none low medium high max", new ReasoningOptions(List.of(), true, BUDGET));
		assertSelectable("none low medium high max", new ReasoningOptions(List.of("none"), false, BUDGET));
	}

	/** Nothing is offered for a model whose reasoning cannot be controlled. */
	public void testNothingSelectable() {
		assertSelectable("", ReasoningOptions.NONE);
		assertSelectable("", levels("default"));
		assertSelectable("", null);
		assertNull(ReasoningSetting.optionsOf(null));
		assertNull(ReasoningSetting.optionsOf(model(false, levels("low", "high"))));
	}

	/** Checks the offered efforts, and that each of them takes effect as chosen. */
	private static void assertSelectable(String expected, ReasoningOptions options) {
		List<ReasoningEffort> selectable = ReasoningSetting.selectable(options);
		assertEquals(expected,
			selectable.stream().map(ReasoningEffort::getExternalName).collect(Collectors.joining(" ")));
		for (ReasoningEffort effort : selectable) {
			ReasoningSetting setting = resolve(effort, options);
			assertFalse(effort + " has no effect", setting instanceof Unset);
			assertEquals(effort == ReasoningEffort.NONE, setting.isOff());
			if (setting instanceof Level level) {
				assertSame(effort, level.effort());
			}
		}
	}

	private static ModelInfo model(boolean reasoning, ReasoningOptions options) {
		return new ModelInfo("test", "Test", new ModelInfo.ModelLimits(200_000, 8_192, 200_000),
			new ModelInfo.ModelCapabilities(reasoning, true, true, false, false,
				new ModelInfo.ModelModalities(List.of("text"), List.of("text")), null, options),
			null, null, false, null);
	}

	/** Names are read without case and surrounding space, an unknown one is an error. */
	public void testParse() {
		for (ReasoningEffort effort : ReasoningEffort.values()) {
			assertSame(effort, ReasoningEffort.parse(effort.getExternalName()));
		}
		assertSame(ReasoningEffort.XHIGH, ReasoningEffort.parse(" XHigh "));
		assertNull(ReasoningEffort.parse(null));
		assertNull(ReasoningEffort.parse(" "));
		for (String invalid : List.of("default", "highest", "5")) {
			try {
				ReasoningEffort.parse(invalid);
				fail("Must be refused: " + invalid);
			} catch (TopLogicException ex) {
				assertEquals(I18NConstants.ERROR_INVALID_REASONING_EFFORT__VALUE_ALLOWED.fill(invalid,
					"none, minimal, low, medium, high, xhigh, max"), ex.getErrorKey());
			}
		}
	}

	private static void assertUnsetExceptNone(ReasoningOptions options) {
		for (ReasoningEffort wish : ReasoningEffort.values()) {
			if (wish != ReasoningEffort.NONE) {
				assertEquals(new Unset(wish), resolve(wish, options));
			}
		}
	}

	/** Checks the level for each wish, in the order of the scale. */
	private static void assertLevels(ReasoningOptions options, String... expected) {
		for (ReasoningEffort wish : ReasoningEffort.values()) {
			assertEquals(wish.getExternalName(), expected[wish.ordinal()], level(wish, options));
		}
	}

	private static ReasoningOptions levels(String... levels) {
		return new ReasoningOptions(List.of(levels), false, null);
	}

	private static String level(ReasoningEffort wish, ReasoningOptions options) {
		return ((Level) resolve(wish, options)).name();
	}

	private static int tokens(ReasoningEffort wish, ReasoningOptions options, int outputLimit) {
		return ((Budget) resolve(wish, options)).tokens(outputLimit);
	}

	private static ReasoningSetting resolve(ReasoningEffort wish, ReasoningOptions options) {
		ReasoningSetting result = ReasoningSetting.resolve(wish, options);
		assertSame(wish, result.wish());
		return result;
	}
}
