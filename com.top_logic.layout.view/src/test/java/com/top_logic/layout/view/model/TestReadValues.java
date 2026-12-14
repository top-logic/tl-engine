/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.model;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.Pointer;

/**
 * Tests which values {@link ReadValues} considers changed.
 */
public class TestReadValues extends AbstractModelAccessTest {

	private static final String MODULE_NAME = "TestViewComputedField";

	private static final String PART_TYPE = MODULE_NAME + ":Part";

	/** An ordered composition. */
	private static final String PARTS = "parts";

	/** An unordered reference. */
	private static final String SPARE_PARTS = "spareParts";

	private TLObject _bolt;

	private TLObject _nut;

	private TLObjectOverlay _order;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_bolt = newObject(PART_TYPE, "Bolt");
		_nut = newObject(PART_TYPE, "Nut");
		_order = new TLObjectOverlay(newObject(MODULE_NAME + ":Order", "house"));
	}

	@Override
	protected void tearDown() throws Exception {
		_order = null;
		_nut = null;
		_bolt = null;
		super.tearDown();
	}

	/** Another order of the values is no change of an unordered attribute, how often one occurs is. */
	public void testUnordered() {
		ReadValues values = read(SPARE_PARTS, List.of(_bolt, _nut));
		_order.tUpdateByName(SPARE_PARTS, List.of(_nut, _bolt));
		assertFalse(values.changed());
		_order.tUpdateByName(SPARE_PARTS, List.of(_nut, _bolt, _nut));
		assertTrue(values.changed());
		_order.tUpdateByName(SPARE_PARTS, List.of(_nut));
		assertTrue(values.changed());
	}

	/** Another order of the values is a change of an ordered attribute. */
	public void testOrdered() {
		ReadValues values = read(PARTS, List.of(_bolt, _nut));
		_order.tUpdateByName(PARTS, List.of(_bolt, _nut));
		assertFalse(values.changed());
		_order.tUpdateByName(PARTS, List.of(_nut, _bolt));
		assertTrue(values.changed());
	}

	private ReadValues read(String attribute, List<TLObject> value) {
		_order.tUpdateByName(attribute, value);
		ReadValues result = new ReadValues(null);
		result.remember(List.of(Pointer.create(_order, _order.tType().getPart(attribute))));
		assertFalse(result.changed());
		return result;
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return suiteWith(TestReadValues.class);
	}

}
