/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.contact.model.migration;

import junit.framework.Test;

import test.com.top_logic.knowledge.service.db2.migration.processor.AbstractStorageTransformTest;

/**
 * Test of the transformation that replaces the navigation steps of the computed attributes of
 * module <code>tl-contact</code> in the stored model.
 */
@SuppressWarnings("javadoc")
public class TestComputedAttributesTransform extends AbstractStorageTransformTest {

	@Override
	protected String getTransform() {
		return "/WEB-INF/kbase/migration/tl-contact/Ticket_31106_computed_attributes.transform.xslt";
	}

	public void testMethods() throws Exception {
		assertMethodReplaced("com.top_logic.contact.business.PersonContact#getFullname()",
			implementation("com.top_logic.contact.business.PersonContactFullNameStorage"));
	}

	public void testStaff() throws Exception {
		assertReplaced("<navigate-backwards type=\"Contacts:Contact.Person\" attribute-name=\"company\"/>",
			"-Contacts:Contact.Person#company",
			query("x -&gt; $x.referers(`Contacts:Contact.Person#company`)"));
	}


	public void testForeignComputation() throws Exception {
		assertUnchanged("<method-call method=\"test.app.MyType#getValue()\"/>", "test.app.MyType#getValue()");
		assertUnchanged("<get-value attribute=\"myAttribute\"/>", "myAttribute");
	}

	public static Test suite() {
		return suite(TestComputedAttributesTransform.class);
	}

}
