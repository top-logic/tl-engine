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

	/** Script reading the attribute "string" of the container. */
	public static final String STRING_OF_PARENT =
		"x -> {c = $x.container(); $c.get($c.type().attribute(\"string\"))}";

	/** Script reading the attribute "string" of a container of the type <code>DemoTypes.A</code>. */
	public static final String STRING_OF_TYPED_PARENT =
		"x -> {c = $x.container(); $c.instanceOf(`DemoTypes:DemoTypes.A`) ? $c.get($c.type().attribute(\"string\")) : null}";

	/** Script reading the attribute "override". */
	public static final String OVERRIDE = "x -> $x.get($x.type().attribute(\"override\"))";

	/** Script locating the folder of the documents of an object. */
	public static final String WEB_FOLDER = "x -> $x.get($x.type().attribute(\"webFolder\"))";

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
		assertReplaced("<chain><config-reference name=\"parent\"/><get-value attribute=\"string\"/></chain>",
			"parent()/string", query(escape(STRING_OF_PARENT)));
		assertReplaced("<chain><config-reference name=\"parent\" spec=\"\"/><type-of type=\"DemoTypes:DemoTypes.A\"/>"
			+ "<get-value attribute=\"string\"/></chain>",
			"parent() / (DemoTypes:DemoTypes.A) / string", query(escape(STRING_OF_TYPED_PARENT)));
		assertUnchanged("<chain><config-reference name=\"parent\"/><get-value attribute=\"myAttribute\"/></chain>",
			"parent()/myAttribute");
	}

	public void testAspects() throws Exception {
		assertReplaced("<get-value attribute=\"override\"/>", "override",
			query(escape(OVERRIDE)));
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
		String folder = "<folder><value locate-attribute-value=\"" + escape(WEB_FOLDER) + "\""
			+ " without-security=\"true\"/></folder>";
		assertReplaced(storage("<document-storage folder-path=\"webFolder\"/>"), folder);
		assertReplaced(storage("<document-storage folder-path=\"webFolder\">" + builder + "</document-storage>"), folder);
		assertReplaced(storage("<document-storage folder-path=\"webFolder\" table=\"myTable\"/>"),
			storage("<document-storage table=\"myTable\"/>") + folder);
		String myFolder = "<folder><value locate-attribute-value=\"x -&gt; $x\"/></folder>";
		assertReplaced(storage("<document-storage folder-path=\"webFolder\"/>") + myFolder, myFolder);
		assertUnchanged(storage("<document-storage folder-path=\"myFolder\"/>"));
		assertUnchanged(storage("<document-storage/>"));
	}

	private static String escape(String script) {
		return script.replace("\"", "&quot;").replace(">", "&gt;");
	}

	public void testForeignComputation() throws Exception {
		assertUnchanged("<method-call method=\"test.app.MyType#getValue()\"/>", "test.app.MyType#getValue()");
		assertUnchanged("<get-value attribute=\"myAttribute\"/>", "myAttribute");
	}

	public static Test suite() {
		return suite(TestComputedAttributesTransform.class);
	}

}
