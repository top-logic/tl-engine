/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.model.migration;

import junit.framework.Test;

import test.com.top_logic.knowledge.service.db2.migration.processor.AbstractAnnotationTransformTest;

/**
 * Test of the transformation that replaces the options and filters that <code>tl-demo</code> defines
 * by name in the stored model.
 */
@SuppressWarnings("javadoc")
public class TestOptionsTransform extends AbstractAnnotationTransformTest {

	@Override
	protected String getTransform() {
		return "/WEB-INF/kbase/migration/tl-demo/Ticket_31107_options_at_attribute.transform.xslt";
	}

	private static final String EVEN_NAME = "$option.instanceOf(`DemoTypes:DemoTypes.All`) &amp;&amp; "
		+ "regex(\"[02468]([^0-9]|$)\").regexSearch($option.get(`DemoTypes:DemoTypes.All#name`))";

	private static final String SIBLINGS = "x -&gt; $x.get(`tl.element:StructuredElement#parent`)"
		+ ".get(`tl.element:StructuredElementContainer#children`).filter(s -&gt; $s != $x)";

	public void testSiblings() throws Exception {
		assertReplaced(options(reference("Siblings")), script(SIBLINGS));
		assertReplaced(options(reference("Siblings")) + constraint(reference("HasEvenNumberInName")),
			filtered(SIBLINGS, EVEN_NAME));
	}

	public void testAssignable() throws Exception {
		assertReplaced(constraint(reference("IsAssignable")),
			script("x -&gt; all(`DemoTypes:C`).filter(o -&gt; $o.get(`DemoTypes:DemoTypes.C.All#isAssignable`))"));
	}

	public void testScriptsWithSeveralLines() throws Exception {
		assertReplaced(constraint(reference("HasEvenNumberInName")), lines("""
			// All objects with an even number in their name
			x -&gt; {
			    even = regex("[02468]([^0-9]|$)");
			    all(`DemoTypes:DemoTypes.All`)
			        .filter(o -&gt; $even.regexSearch($o.get(`DemoTypes:DemoTypes.All#name`)))
			}"""));
		assertReplaced(constraint(reference("ChildOfDependency1")), lines("""
			// All objects of type C at or below the object selected in dependency1
			x -&gt; {
			    ancestor = $x.get(`DemoTypes:DemoTypes.A#dependency1`);
			    all(`DemoTypes:C`)
			        .filter(c -&gt; $c.recursion(n -&gt; $n.get(`tl.element:StructuredElement#parent`)).containsElement($ancestor))
			}"""));
	}

	/** References the module does not define are left to the module that does. */
	public void testForeign() throws Exception {
		assertUnchanged(options(reference("MyOptions")));
		assertUnchanged(constraint(reference("MyFilter")));
		assertUnchanged("<constraints><check><constraint>" + reference("IsAssignable")
			+ "</constraint></check></constraints>");
	}

	private static String lines(String function) {
		return options("<options-by-expression><function>" + function + "</function></options-by-expression>");
	}

	private static String options(String contents) {
		return "<options>" + contents + "</options>";
	}

	private static String constraint(String contents) {
		return "<constraint>" + contents + "</constraint>";
	}

	private static String reference(String name) {
		return "<config-reference name=\"" + name + "\"/>";
	}

	private static String script(String function) {
		return options("<options-by-expression function=\"" + function + "\"/>");
	}

	private static String filtered(String function, String condition) {
		return options("<options-by-expression><function>x -&gt; {\n    options = " + function
			+ "\n    ;\n    $options($x).filter(option -&gt; " + condition + ")\n}</function></options-by-expression>");
	}

	public static Test suite() {
		return suite(TestOptionsTransform.class);
	}

}
