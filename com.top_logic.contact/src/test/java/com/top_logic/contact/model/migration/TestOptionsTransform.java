/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.contact.model.migration;

import junit.framework.Test;

import test.com.top_logic.knowledge.service.db2.migration.processor.AbstractAnnotationTransformTest;

/**
 * Test of the transformation that replaces the options and filters that <code>tl-contact</code> defines
 * by name in the stored model.
 */
@SuppressWarnings("javadoc")
public class TestOptionsTransform extends AbstractAnnotationTransformTest {

	@Override
	protected String getTransform() {
		return "/WEB-INF/kbase/migration/tl-contact/Ticket_31107_options_at_attribute.transform.xslt";
	}

	private static final String FILTERS = "com.top_logic.contact.filter.";

	private static final String PERSONS = "x -&gt; all(`Contacts:PersonContact`)";

	private static final String COMPANIES = "x -&gt; all(`Contacts:CompanyContact`)";

	private static final String IS_PERSON = "$option.instanceOf(`Contacts:PersonContact`)";

	private static String companies(String flag) {
		return COMPANIES + ".filter(company -&gt; $company.get(`Contacts:Contact.Company#" + flag + "`))";
	}

	private static String filter(String className) {
		return constraint("<filter class=\"" + FILTERS + className + "\"/>");
	}

	private static String generator(String className) {
		return options("<generator class=\"" + FILTERS + className + "\"/>");
	}

	public void testOptions() throws Exception {
		assertReplaced(options(reference("PersonContact")), script(PERSONS));
		assertReplaced(options(reference("AnyPersonContact")), script(PERSONS));
		assertReplaced(options(reference("Supplier")), script(companies("supplier")));
		assertReplaced(options(reference("Client")), script(companies("client")));
		assertReplaced(generator("CachedPersonContactGenerator"), script(PERSONS));
		assertReplaced(generator("CachedSupplierGenerator"), script(companies("supplier")));
		assertReplaced(generator("CachedClientGenerator"), script(companies("client")));
	}

	public void testFilters() throws Exception {
		assertReplaced(constraint(reference("PersonContact")), script(PERSONS));
		assertReplaced(constraint(reference("CompanyContact")), script(COMPANIES));
		assertReplaced(constraint(reference("Supplier")), script(companies("supplier")));
		assertReplaced(constraint(reference("Client")), script(companies("client")));
		assertReplaced(filter("PersonContactFilter"), script(PERSONS));
		assertReplaced(filter("CompanyContactFilter"), script(COMPANIES));
		assertReplaced(filter("SupplierFilter"), script(companies("supplier")));
		assertReplaced(filter("ClientFilter"), script(companies("client")));
		assertReplaced(filter("AlivePersonContactFilter"),
			script(PERSONS + ".filter(person -&gt; $person.get(`Contacts:PersonContact#account`) != null)"));
	}

	/** An attribute of an application keeps both its options and their restriction. */
	public void testFilteredOptions() throws Exception {
		String own = "x -&gt; $x.get(`my:A#b`)";
		assertReplaced(script(own) + constraint(reference("PersonContact")), filtered(own, IS_PERSON));
		assertReplaced(constraint(reference("PersonContact")) + script(own), filtered(own, IS_PERSON));
		assertReplaced(options("<options-by-expression><function>" + own + "</function></options-by-expression>")
			+ constraint(reference("PersonContact")), filtered(own, IS_PERSON));
		assertReplaced(options(reference("AnyPersonContact")) + constraint(reference("PersonContact")),
			filtered(PERSONS, IS_PERSON));
		assertReplaced(script(own) + constraint(reference("Supplier")), filtered(own,
			"$option.instanceOf(`Contacts:CompanyContact`) &amp;&amp; $option.get(`Contacts:Contact.Company#supplier`)"));
	}

	public void testKeepsSettingsOfOptions() throws Exception {
		String order = " alphabetic-order=\"true\"";
		assertReplaced(
			options("<options-by-expression" + order + " function=\"x -&gt; null\"/>")
				+ constraint(reference("PersonContact")),
			filtered("x -&gt; null", IS_PERSON).replace("<options-by-expression", "<options-by-expression" + order));
	}

	public void testFactory() throws Exception {
		assertReplaced("<factory value=\"com.top_logic.contact.orgunit.DefaultOrgUnitFactory\"/>",
			"<factory value=\"com.top_logic.contact.orgunit.OrgUnitFactory\"/>");
		assertUnchanged("<factory value=\"com.top_logic.contact.business.ContactFactory\"/>");
	}

	/** References the module does not define are left to the module that does. */
	public void testForeign() throws Exception {
		assertUnchanged(options(reference("MyOptions")));
		assertUnchanged(constraint(reference("MyFilter")));
		assertUnchanged(options(reference("MyOptions")) + constraint(reference("PersonContact")));
		assertUnchanged(options("<generator class=\"com.top_logic.element.meta.kbbased.filtergen.EmptyGenerator\"/>"));
	}

	/** The checks of a value are another annotation. */
	public void testValueConstraints() throws Exception {
		assertUnchanged("<constraints><check><constraint>" + reference("PersonContact")
			+ "</constraint></check></constraints>");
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
