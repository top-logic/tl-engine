/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.binary;

import java.util.ArrayList;
import java.util.List;

import junit.framework.TestCase;

import org.xhtmlrenderer.layout.breaker.BreakPoint;
import org.xhtmlrenderer.layout.breaker.BreakPointsProvider;
import org.xhtmlrenderer.layout.breaker.DefaultLineBreakingStrategy;

/**
 * Test of {@link QuoteAwareLineBreakingStrategy}.
 */
public class TestQuoteAwareLineBreakingStrategy extends TestCase {

	public void testGermanQuotes() {
		assertEquals(List.of("Er ", "sagte ", "„Hallo“ ", "und ", "ging."), lines("Er sagte „Hallo“ und ging."));
		assertEquals(List.of("Das ", "ist ", "‚klein‘ ", "hier"), lines("Das ist ‚klein‘ hier"));
	}

	public void testGuillemets() {
		assertEquals(List.of("Er ", "»sagt« ", "es"), lines("Er »sagt« es"));
		assertEquals(List.of("Il ", "dit ", "« ", "bonjour ", "» ", "ici"), lines("Il dit « bonjour » ici"));
	}

	public void testEnglishQuotes() {
		assertEquals(List.of("He ", "said ", "“Hello” ", "to ", "her"), lines("He said “Hello” to her"));
	}

	public void testApostrophe() {
		assertEquals(List.of("geht’s ", "weiter"), lines("geht’s weiter"));
	}

	public void testQuoteAtStartAndEnd() {
		assertEquals(List.of("„Hallo“"), lines("„Hallo“"));
	}

	private static List<String> lines(String text) {
		BreakPointsProvider breakPoints = new QuoteAwareLineBreakingStrategy(new DefaultLineBreakingStrategy())
			.getBreakPointsProvider(text, "de", null);
		List<String> result = new ArrayList<>();
		int start = 0;
		for (BreakPoint next = breakPoints.next(); next.getPosition() >= 0; next = breakPoints.next()) {
			result.add(text.substring(start, next.getPosition()));
			start = next.getPosition();
		}
		return result;
	}

}
