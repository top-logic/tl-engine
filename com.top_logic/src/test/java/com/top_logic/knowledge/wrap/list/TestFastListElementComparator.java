/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.wrap.list;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.annotate.util.AttributeSettings;
import com.top_logic.model.config.annotation.UnorderedEnum;
import com.top_logic.model.impl.TLModelImpl;
import com.top_logic.model.util.TLModelUtil;

/**
 * Test for {@link FastListElementComparator}.
 */
public class TestFastListElementComparator extends TestCase {

	/** A language that places "Ä" after "Z", in contrast to German. */
	private static final Locale SWEDISH = Locale.forLanguageTag("sv");

	private TLEnumeration _places;

	private TLClassifier _zoo;

	private TLClassifier _doctors;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_places = TLModelUtil.addEnumeration(TLModelUtil.addModule(new TLModelImpl(), "test.order"), "Place");
		_zoo = TLModelUtil.addClassifier(_places, "Zoo");
		_doctors = TLModelUtil.addClassifier(_places, "Ärzte");
	}

	/** A comparator that is kept sorts by the labels in the language at the time of the sort. */
	public void testLabelsFollowLanguage() {
		_places.setAnnotation(TypedConfiguration.newConfigItem(UnorderedEnum.class));
		Comparator<TLClassifier> order = new FastListElementComparator();

		assertOrder(Locale.GERMAN, order, _doctors, _zoo);
		assertOrder(SWEDISH, order, _zoo, _doctors);
	}

	/** Classifiers of an ordered enumeration have their positions as order in every language. */
	public void testPositions() {
		assertOrder(Locale.GERMAN, new FastListElementComparator(), _zoo, _doctors);
	}

	private void assertOrder(Locale locale, Comparator<TLClassifier> order, TLClassifier... expected) {
		ThreadContext user = ThreadContextManager.getManager().newSubSessionContext();
		user.setCurrentLocale(locale);
		ThreadContextManager.inContext(user, () -> {
			for (List<TLClassifier> stored : List.of(List.of(_zoo, _doctors), List.of(_doctors, _zoo))) {
				List<TLClassifier> sorted = new ArrayList<>(stored);
				sorted.sort(order);
				assertEquals(List.of(expected), sorted);
			}
		});
	}

	/** Test suite requiring the {@link ThreadContextManager} creating the sessions. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(TestFastListElementComparator.class,
			ThreadContextManager.Module.INSTANCE, TypeIndex.Module.INSTANCE,
			AttributeSettings.Module.INSTANCE));
	}

}
