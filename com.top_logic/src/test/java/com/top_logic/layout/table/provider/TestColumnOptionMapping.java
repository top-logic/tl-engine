/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.table.provider;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;

/**
 * Test for {@link ColumnOptionMapping}: a stored column name is translated to the option standing
 * for it and back, also where no options are offered at all.
 */
public class TestColumnOptionMapping extends TestCase {

	/** The technical name of the column the options offer. */
	private static final String KNOWN = "name";

	/** The technical name of a column the options do not offer. */
	private static final String UNKNOWN = "removedColumn";

	private final ColumnOptionMapping _mapping = new ColumnOptionMapping();

	private final ColumnOption _known = new PseudoColumn(ResKey.text("Name"), KNOWN);

	private final List<ColumnOption> _options = List.of(_known);

	/** A name the options offer gives the offered column itself. */
	public void testAKnownNameGivesTheOfferedColumn() {
		assertSame(_known, _mapping.asOption(_options, KNOWN));
	}

	/** A name the offered options do not stand for has no option. */
	public void testAnUnknownNameHasNoOptionAmongOfferedOnes() {
		assertNull(_mapping.asOption(_options, UNKNOWN));
	}

	/** Where no options are offered, a name gives an option labelled with it. */
	public void testANameIsKeptWithoutOptions() {
		Object option = _mapping.asOption(List.of(), UNKNOWN);

		assertTrue("The name must not vanish: " + option, option instanceof ColumnOption);
		assertEquals(UNKNOWN, ((ColumnOption) option).getLabel());
	}

	/** The option kept for a name without options is stored as that name again. */
	public void testANameKeptWithoutOptionsIsStoredUnchanged() {
		assertEquals(UNKNOWN, _mapping.toSelection(_mapping.asOption(List.of(), UNKNOWN)));
	}

	/** An offered column is stored as its name. */
	public void testAKnownNameIsStoredUnchanged() {
		assertEquals(KNOWN, _mapping.toSelection(_mapping.asOption(_options, KNOWN)));
	}

	/**
	 * The test suite, starting the resources the label of an option is looked up in.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestColumnOptionMapping.class, ResourcesModule.Module.INSTANCE));
	}

}
