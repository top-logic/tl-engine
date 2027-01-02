/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.migration;

import junit.framework.Test;

import test.com.top_logic.knowledge.service.db2.migration.processor.AbstractAnnotationTransformTest;

/**
 * Test of the transformation that replaces the options and filters that <code>tl-element</code> defines
 * by name in the stored model.
 */
@SuppressWarnings("javadoc")
public class TestOptionsTransform extends AbstractAnnotationTransformTest {

	@Override
	protected String getTransform() {
		return "/WEB-INF/kbase/migration/tl-element/Ticket_31107_options_at_attribute.transform.xslt";
	}

	private static final String FILTERGEN = "com.top_logic.element.meta.kbbased.filtergen.";

	private static final String LANGUAGES = options(generator("SupportedLocalesGenerator"));

	private static final String NO_OPTIONS = options(generator("EmptyGenerator"));

	private static String generator(String className) {
		return "<generator class=\"" + FILTERGEN + className + "\"/>";
	}

	public void testGenerators() throws Exception {
		assertReplaced(options(reference("supportedLocales")), LANGUAGES);
		assertReplaced(options(reference("empty")), NO_OPTIONS);
		assertReplaced(options("<generator class=\"com.top_logic.element.meta.kbbased.NamedOptions\" name=\"empty\"/>"),
			NO_OPTIONS);
	}

	public void testClassification() throws Exception {
		assertReplaced(options(reference("classification(my.enum)")), "");
	}

	/** The scripts are read by the module of the TL-Script options. */
	public void testMandator() throws Exception {
		assertTransformed(constraint(reference("Mandator")), script("x -&gt; all(`mandatorStructure:Mandator.all`)"));
		assertTransformed(
			constraint("<filter class=\"com.top_logic.element.structured.util.MandatorFilter\"/>"),
			script("x -&gt; all(`mandatorStructure:Mandator.all`)"));
		assertTransformed(script("x -&gt; $x.get(`my:A#b`)") + constraint(reference("Mandator")),
			filtered("x -&gt; $x.get(`my:A#b`)", "$option.instanceOf(`mandatorStructure:Mandator.all`)"));
	}

	/** Without options, there is nothing to filter. */
	public void testFilterWithoutOptions() throws Exception {
		assertReplaced(options(reference("empty")) + constraint(reference("MyFilter")), NO_OPTIONS);
		assertReplaced(constraint(reference("MyFilter")) + options(reference("empty")), NO_OPTIONS);
		assertReplaced(NO_OPTIONS + constraint(reference("MyFilter")), NO_OPTIONS);
	}

	public void testConfigType() throws Exception {
		assertReplaced(
			"<annotation config:interface=\"com.top_logic.element.config.annotation.ConfigType\" value=\"X\"/>",
			"<annotation config:interface=\"com.top_logic.model.annotate.ConfigType\" value=\"X\"/>");
	}

	/** References the module does not define are left to the module that does. */
	public void testForeign() throws Exception {
		assertUnchanged(options(reference("MyOptions")));
		assertUnchanged(constraint(reference("MyFilter")));
		assertUnchanged(options(reference("MyOptions")) + constraint(reference("Mandator")));
		assertUnchanged(constraint(reference("CurrentAttributedDocument")));
		assertUnchanged(script("x -&gt; $x.get(`my:A#b`)"));
		assertUnchanged(LANGUAGES);
	}

	/** The checks of a value are another annotation. */
	public void testValueConstraints() throws Exception {
		assertUnchanged("<constraints><check><constraint>" + reference("Mandator")
			+ "</constraint></check><constraint-by-expression check=\"v -&gt; null\"/></constraints>");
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
