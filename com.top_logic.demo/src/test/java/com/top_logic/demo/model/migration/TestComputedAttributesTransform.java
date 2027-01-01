/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.model.migration;

import junit.framework.Test;

import test.com.top_logic.knowledge.service.db2.migration.processor.AbstractStorageTransformTest;

/**
 * Test of the transformation that replaces the navigation steps of the computed attributes of
 * module <code>tl-demo</code> in the stored model.
 */
@SuppressWarnings("javadoc")
public class TestComputedAttributesTransform extends AbstractStorageTransformTest {

	@Override
	protected String getTransform() {
		return "/WEB-INF/kbase/migration/tl-demo/Ticket_31106_computed_attributes.transform.xslt";
	}

	public void testRevisions() throws Exception {
		assertRevision("tCreator", "getCreator", "createRevision", "author");
		assertRevision("tCreationDate", "getCreated", "createRevision", "date");
		assertRevision("tLastModifier", "getModifier", "modifiedRevision", "author");
		assertRevision("tLastModificationDate", "getModified", "modifiedRevision", "date");
	}

	private void assertRevision(String method, String wrapperMethod, String function, String attribute)
			throws Exception {
		String expected = query("x -&gt; $x." + function + "().get(`tl.core:Revision#" + attribute + "`)");
		assertMethodReplaced("com.top_logic.model.TLObject#" + method + "()", expected);
		assertMethodReplaced("com.top_logic.knowledge.wrap.Wrapper#" + wrapperMethod + "()", expected);
		for (String type : new String[] { "com.top_logic.demo.model.types.DemoTypesA",
			"com.top_logic.demo.model.plain.wrap.A" }) {
			assertMethodReplaced(type + "#" + method + "()", expected);
			assertMethodReplaced(type + "#" + wrapperMethod + "()", expected);
		}
	}

	public void testAttributesOfParent() throws Exception {
		assertReplaced("<chain><config-reference name=\"parent\"/><get-value attribute=\"i18NStringNormal\"/></chain>",
			"parent()/i18NStringNormal",
			query("x -&gt; $x.container().get(`DemoTypes:DemoTypes.A#i18NStringNormal`)"));
		assertReplaced("<chain><config-reference name=\"parent\" spec=\"\"/><type-of type=\"DemoTypes:DemoTypes.A\"/>"
			+ "<get-value attribute=\"singleStructure\"/></chain>",
			"parent() / (DemoTypes:DemoTypes.A) / singleStructure",
			query("x -&gt; $x.container().get(`DemoTypes:DemoTypes.A#singleStructure`)"));
		assertUnchanged("<chain><config-reference name=\"parent\"/><get-value attribute=\"myAttribute\"/></chain>",
			"parent()/myAttribute");
	}

	public void testAspects() throws Exception {
		assertReplaced("<get-value attribute=\"override\"/>", "override",
			query("x -&gt; $x.get(`tl.demo.aspect:A#override`)"));
		assertReplaced("<config-reference name=\"self\" spec=\"\"/>", "self()", query("x -&gt; $x"));
	}

	public void testInverseReferences() throws Exception {
		assertInverse("DemoTypes:DemoTypes.A", "structure");
		assertInverse("DemoTypes:DemoTypes.A", "typedWrapperC");
		assertInverse("DemoPlain:DemoPlain.A", "typedWrapper");
	}

	private void assertInverse(String type, String attribute) throws Exception {
		assertReplaced("<navigate-backwards type=\"" + type + "\" attribute-name=\"" + attribute + "\"/>",
			"-" + type + "#" + attribute,
			query("x -&gt; $x.referers(`" + type + "#" + attribute + "`)"));
	}

	public void testFolder() throws Exception {
		String builder = "<reference-builder class=\"com.top_logic.element.meta.DefaultReferenceBuilder\"/>";
		assertStorageRemoved("<document-storage folder-path=\"webFolder\"/>");
		assertStorageRemoved("<document-storage folder-path=\"webFolder\">" + builder + "</document-storage>");
		assertUnchanged(storage("<document-storage folder-path=\"myFolder\"/>"));
		assertUnchanged(storage("<document-storage/>"));
	}


	public void testForeignComputation() throws Exception {
		assertUnchanged("<method-call method=\"test.app.MyType#getValue()\"/>", "test.app.MyType#getValue()");
		assertUnchanged("<get-value attribute=\"myAttribute\"/>", "myAttribute");
	}

	public static Test suite() {
		return suite(TestComputedAttributesTransform.class);
	}

}
