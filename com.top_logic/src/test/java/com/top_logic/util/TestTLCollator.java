/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;

/**
 * Test for {@link TLCollator}.
 */
public class TestTLCollator extends TestCase {

	/** A language that places "Ä" after "Z", in contrast to German. */
	private static final Locale SWEDISH = Locale.forLanguageTag("sv");

	private static final List<String> GERMAN_ORDER = List.of("apfel", "Arzt", "Ärzte", "Bank", "Öl", "Zoo");

	private static final List<String> SWEDISH_ORDER = List.of("apfel", "Arzt", "Bank", "Zoo", "Ärzte", "Öl");

	private static final List<Supplier<TLCollator>> VARIANTS =
		List.of(TLCollator::new, TLCollator::newCachingInstance, TLCollator::current);

	/** Different texts never compare to zero, even if the language does not distinguish them. */
	public void testDifferentTextsAreNeverEqual() {
		String plain = "Arzt";
		String control = "Arzt\u0001";
		assertEquals("Precondition: the language ignores the control character.", 0,
			Collator.getInstance(Locale.GERMAN).compare(plain, control));

		inLocale(Locale.GERMAN, () -> {
			for (Supplier<TLCollator> variant : VARIANTS) {
				TLCollator collator = variant.get();
				assertTrue(collator.compare(plain, control) < 0);
				assertTrue(collator.compare(control, plain) > 0);
				assertEquals(0, collator.compare(control, new String(control)));
				assertTrue("The language decides first.", collator.compare(control, "Ärzte") < 0);
			}
		});
	}

	/** <code>null</code> is the empty text. */
	public void testNull() {
		inLocale(Locale.GERMAN, () -> {
			for (Supplier<TLCollator> variant : VARIANTS) {
				TLCollator collator = variant.get();
				assertEquals(0, collator.compare(null, null));
				assertEquals(0, collator.compare(null, ""));
				assertTrue(collator.compare(null, "a") < 0);
				assertTrue(collator.compare("a", null) > 0);
			}
		});
	}

	/** Each {@link TLCollator} has the language of the session at the time it is obtained. */
	public void testFollowsLanguage() {
		ThreadContext session = ThreadContextManager.getManager().newSubSessionContext();
		ThreadContextManager.inContext(session, () -> {
			for (Supplier<TLCollator> variant : VARIANTS) {
				session.setCurrentLocale(Locale.GERMAN);
				assertEquals(GERMAN_ORDER, sorted(variant.get()));
				session.setCurrentLocale(SWEDISH);
				assertEquals(SWEDISH_ORDER, sorted(variant.get()));
				session.setCurrentLocale(Locale.GERMAN);
				assertEquals(GERMAN_ORDER, sorted(variant.get()));
			}
		});
	}

	/** Without a session, the default language of the virtual machine applies. */
	public void testWithoutSession() throws Exception {
		ExecutorService thread = Executors.newSingleThreadExecutor();
		try {
			Callable<List<String>> job = () -> {
				assertNull(ThreadContext.getThreadContext());
				return sorted(TLCollator.current());
			};
			assertEquals(SWEDISH_ORDER,
				BasicTestCase.executeInDefaultLocale(SWEDISH, () -> resultOf(thread.submit(job))));
			assertEquals(GERMAN_ORDER,
				BasicTestCase.executeInDefaultLocale(Locale.GERMAN, () -> resultOf(thread.submit(job))));
		} finally {
			thread.shutdownNow();
		}
	}

	/** Threads sorting for users of different languages do not influence each other. */
	public void testConcurrentUsers() throws Exception {
		ExecutorService threads = Executors.newFixedThreadPool(4);
		try {
			List<Future<?>> jobs = new ArrayList<>();
			for (int n = 0; n < 400; n++) {
				boolean german = n % 2 == 0;
				jobs.add(threads.submit(() -> inLocale(german ? Locale.GERMAN : SWEDISH, () -> {
					List<String> result = new ArrayList<>(GERMAN_ORDER);
					Collections.shuffle(result);
					result.sort((left, right) -> TLCollator.current().compare(left, right));
					assertEquals(german ? GERMAN_ORDER : SWEDISH_ORDER, result);
				})));
			}
			for (Future<?> job : jobs) {
				job.get();
			}
		} finally {
			threads.shutdownNow();
		}
	}

	/** The caching variant establishes the same order. */
	public void testCachingHasSameOrder() {
		inLocale(Locale.GERMAN, () -> {
			String alphabet = "aAäÄbBzZßsé -.,'19\u0001\u0308";
			Random random = new Random(42);
			TLCollator plain = new TLCollator();
			TLCollator caching = TLCollator.newCachingInstance();
			for (int n = 0; n < 20000; n++) {
				String left = text(random, alphabet);
				String right = text(random, alphabet);
				assertEquals("'" + left + "' and '" + right + "'",
					Integer.signum(plain.compare(left, right)), Integer.signum(caching.compare(left, right)));
			}
		});
	}

	private static String text(Random random, String alphabet) {
		StringBuilder result = new StringBuilder();
		for (int n = random.nextInt(6); n > 0; n--) {
			result.append(alphabet.charAt(random.nextInt(alphabet.length())));
		}
		return result.toString();
	}

	private static List<String> sorted(TLCollator collator) {
		List<String> result = new ArrayList<>(GERMAN_ORDER);
		Collections.reverse(result);
		result.sort(collator);
		return result;
	}

	private static <T> T resultOf(Future<T> future) {
		try {
			return future.get();
		} catch (Exception ex) {
			throw new AssertionError(ex);
		}
	}

	private static void inLocale(Locale locale, Runnable check) {
		ThreadContext user = ThreadContextManager.getManager().newSubSessionContext();
		user.setCurrentLocale(locale);
		ThreadContextManager.inContext(user, check::run);
	}

	/** Test suite requiring the {@link ThreadContextManager} creating the sessions. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestTLCollator.class, ThreadContextManager.Module.INSTANCE));
	}

}
