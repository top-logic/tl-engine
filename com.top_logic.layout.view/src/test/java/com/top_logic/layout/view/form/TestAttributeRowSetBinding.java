/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import junit.framework.Test;

import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;

/**
 * The row type of an {@link AttributeRowSetBinding} is the class its reference points to, and there
 * is none for a reference to the values of an enumeration.
 */
public class TestAttributeRowSetBinding extends AbstractModelAccessTest {

	private static final String MODULE = "TestViewValueTransfer";

	/**
	 * A reference to objects of a class has that class as its row type; a reference to an
	 * enumeration has none, instead of failing.
	 */
	public void testRowType() {
		// Only the type of the object counts: it is not stored.
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject entry = DynamicModelService.getFactoryFor(MODULE)
				.createObject((TLClass) TLModelUtil.findType(MODULE + ":Entry"));

			AttributeRowSetBinding tags = new AttributeRowSetBinding("tags");
			assertTrue(tags.resolve(entry));
			assertEquals(TLModelUtil.findType(MODULE + ":Tag"), tags.getRowType());

			AttributeRowSetBinding phase = new AttributeRowSetBinding("phase");
			assertTrue(phase.resolve(entry));
			assertNull("The values of an enumeration are no objects of a class.", phase.getRowType());
		}
	}

	/** The suite of tests. */
	public static Test suite() {
		return suiteWith(TestAttributeRowSetBinding.class);
	}

}
