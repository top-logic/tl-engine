/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.util.TLContext;

/**
 * Test for {@link LabelComparator}.
 */
public class TestLabelComparator extends TestCase {

	/** A language that places "Ä" after "Z", in contrast to German. */
	private static final Locale SWEDISH = Locale.forLanguageTag("sv");

	private static final LabelProvider LABELS = String::valueOf;

	private static final List<String> NAMES = List.of("Zoo", "Ärzte", "Arzt");

	/** Only the same label is equal, also with a {@link Collator} that does not distinguish labels. */
	public void testDifferentLabelsAreNeverEqual() {
		Collator primary = Collator.getInstance(Locale.GERMAN);
		primary.setStrength(Collator.PRIMARY);
		inLocale(Locale.GERMAN, () -> {
			for (Comparator<Object> order : List.<Comparator<Object>> of(LabelComparator.newInstance(LABELS),
				LabelComparator.newCachingInstance(LABELS), LabelComparator.newInstance(LABELS, primary),
				LabelComparator.newCachingInstance(LABELS).withCurrentLabels())) {
				assertTrue(order.compare("Arzt", "Arzt\u0001") < 0);
				assertTrue(order.compare("Arzt\u0001", "Arzt") > 0);
				assertEquals(0, order.compare("Arzt", new StringBuilder("Arzt")));
				assertEquals(0, order.compare(null, null));
				assertTrue(order.compare(null, "") < 0);
			}
			assertTrue(LabelComparator.newInstance(LABELS, primary).compare("Ärzte", "arzte") != 0);
		});
	}

	/** A comparator sorts in the language at the time of the sort, not at the time of its creation. */
	public void testFollowsLanguage() {
		List<LabelComparator> kept = new ArrayList<>();
		inLocale(SWEDISH, () -> {
			kept.add(LabelComparator.newInstance(LABELS));
			kept.add(LabelComparator.newCachingInstance(LABELS));
			for (LabelComparator order : kept) {
				assertEquals(List.of("Arzt", "Zoo", "Ärzte"), sorted(order));
			}
		});
		inLocale(Locale.GERMAN, () -> {
			for (LabelComparator order : kept) {
				assertEquals(List.of("Arzt", "Ärzte", "Zoo"), sorted(order));
				assertEquals(List.of("Arzt", "Ärzte", "Zoo"), sorted(order.withCurrentLabels()));
			}
		});
		inLocale(SWEDISH, () -> {
			for (LabelComparator order : kept) {
				assertEquals(List.of("Arzt", "Zoo", "Ärzte"), sorted(order.withCurrentLabels()));
			}
		});
	}

	/** The labels cached for one language are not used for another one. */
	public void testCachedLabelsFollowLanguage() {
		LabelProvider labels =
			CachedLabelProvider.newInstance(object -> object + " " + TLContext.getLocale().getLanguage());
		inLocale(Locale.GERMAN, () -> assertEquals("x de", labels.getLabel("x")));
		inLocale(Locale.ENGLISH, () -> assertEquals("x en", labels.getLabel("x")));
	}

	/** The given {@link Collator} decides, whatever the language of the user is. */
	public void testExplicitCollator() {
		LabelComparator order = LabelComparator.newInstance(LABELS, Collator.getInstance(SWEDISH));
		inLocale(Locale.GERMAN, () -> assertEquals(List.of("Arzt", "Zoo", "Ärzte"), sorted(order)));
	}

	private static List<String> sorted(Comparator<Object> order) {
		List<String> result = new ArrayList<>(NAMES);
		result.sort(order);
		return result;
	}

	private static void inLocale(Locale locale, Runnable check) {
		ThreadContext user = ThreadContextManager.getManager().newSubSessionContext();
		user.setCurrentLocale(locale);
		ThreadContextManager.inContext(user, check::run);
	}

	/** Test suite requiring the {@link ThreadContextManager} creating the sessions. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestLabelComparator.class, ThreadContextManager.Module.INSTANCE));
	}

}
