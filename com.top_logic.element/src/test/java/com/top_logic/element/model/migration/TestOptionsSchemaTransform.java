/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration;

import java.io.StringReader;
import java.io.StringWriter;

import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.basic.xml.XsltUtil;

/**
 * Test of the transformation that removes the computed attribute <code>constraint</code> from the
 * stored table definition.
 */
@SuppressWarnings("javadoc")
public class TestOptionsSchemaTransform extends TestCase {

	private static final String TRANSFORM =
		"/WEB-INF/kbase/migration/tl-element/Ticket_31107_options_at_attribute.schema.xslt";

	private static final String FILTER = computed("constraint", "com.top_logic.element.meta.kbbased.TLConstraintFactory");

	private static final String OTHER_CLASS = computed("constraint", "my.app.OtherFactory");

	private static final String OTHER_ATTRIBUTE = computed("options", "my.app.OptionsFactory");

	private static final String COLUMN = "<mo_attribute att_name=\"name\" att_type=\"String\"/>";

	public void testRemovesFilter() throws Exception {
		assertEquals(type(COLUMN + OTHER_ATTRIBUTE), transform(type(COLUMN + FILTER + OTHER_ATTRIBUTE)));
	}

	public void testKeepsOtherAttributes() throws Exception {
		String original = type(COLUMN + OTHER_CLASS + OTHER_ATTRIBUTE);
		assertEquals(original, transform(original));
	}

	private static String computed(String name, String factory) {
		return "<mo_attribute att_name=\"" + name + "\"><storage><value-factory class=\"" + factory
			+ "\"/></storage></mo_attribute>";
	}

	private static String type(String contents) {
		return "<metaobject object_name=\"MetaAttribute\">" + contents + "</metaobject>";
	}

	private static String transform(String schema) throws Exception {
		StringWriter result = new StringWriter();
		XsltUtil.createTransformer(TRANSFORM, false)
			.transform(new StreamSource(new StringReader(schema)), new StreamResult(result));
		return result.toString().replaceFirst("^<\\?xml[^>]*>\\s*", "");
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(TestOptionsSchemaTransform.class);
	}

}
