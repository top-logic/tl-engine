/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.react;

import java.io.InputStream;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;

import junit.framework.Test;

import org.w3c.dom.Document;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.form.validation.FormValidationModel;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.form.TLObjectOverlay;
import com.top_logic.model.TLObject;
import com.top_logic.model.form.ValidationResult;

/**
 * Test of the tab "Edited row by row" of the view <code>demo/table-columns.view.xml</code>: the
 * scripts of its command "Merge", and the warning about a milestone name used twice.
 */
@SuppressWarnings("javadoc")
public class TestMergeMilestones extends AbstractSearchExpressionTest {

	private static final String VIEW = "demo/table-columns.view.xml";

	private static final String COMMAND = "//generic-command[@name='mergeMilestones']";

	private static final String MILESTONE = "tl.demo.projectManagement:Milestone";

	private static final String NAME = "name";

	private static final String TICKETS = "tickets";

	private TLObject _m1;

	private TLObject _m2;

	private TLObject _m3;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		clear();
		change("file -> $file.instanceImport()",
			FileManager.getInstance().getData("/WEB-INF/data/Z01_Project.objects.xml"));
		_m1 = milestone("M1");
		_m2 = milestone("M2");
		_m3 = milestone("M3");
	}

	@Override
	protected void tearDown() throws Exception {
		clear();
		super.tearDown();
	}

	private void clear() throws Exception {
		change("x -> { all(`tl.demo.projectManagement:ProjectScope`).delete(); all(`" + MILESTONE + "`).delete();"
			+ " all(`Contacts:PersonContact`).filter(c -> $c.get(`Contacts:PersonContact#account`) == null).delete(); }",
			null);
	}

	public void testView() throws Exception {
		assertNotNull(ViewLoader.loadView(ViewLoader.fullPath(VIEW)));
	}

	/** The selection in display order, as the stored objects of the rows, which are edit buffers. */
	public void testSelection() throws Exception {
		TLObjectOverlay m1 = new TLObjectOverlay(_m1);
		TLObjectOverlay m2 = new TLObjectOverlay(_m2);
		TLObjectOverlay m3 = new TLObjectOverlay(_m3);
		List<?> rows = List.of(m3, m2, m1);

		assertSelection(List.of(_m2, _m1), Set.of(m1, m2), rows);
		assertSelection(List.of(_m3), m3, rows);
		assertSelection(List.of(), null, rows);
		assertSelection(List.of(), null, null);
	}

	private void assertSelection(List<?> expected, Object selection, Object rows) throws Exception {
		Collection<?> result = (Collection<?>) execute(search("selection -> rows -> "
			+ script("//derived-channel[@name='milestonesToMerge']/expr")), selection, rows);
		assertEquals(expected.size(), result.size());
		int n = 0;
		for (Object element : result) {
			assertSame(expected.get(n++), element);
		}
	}

	/** The command needs two milestones, and moves no ticket to another project. */
	public void testExecutability() throws Exception {
		assertNotNull(disabled(1, List.of()));
		assertNotNull(disabled(1, List.of(_m1)));
		assertNull(disabled(1, List.of(_m1, _m2)));

		assertNull(disabled(2, List.of()));
		assertNull(disabled(2, List.of(_m1, _m2)));
		assertNotNull(disabled(2, List.of(_m1, _m3)));
	}

	private Object disabled(int rule, List<?> milestones) throws Exception {
		return execute(
			search("milestones -> " + script("(" + COMMAND + "/executability/disabled-if)[" + rule + "]/@expr")),
			milestones);
	}

	/** The tickets of the other milestones move to the first one. */
	public void testMerge() throws Exception {
		assertEquals(2, tickets(_m1).size());
		assertEquals(1, tickets(_m2).size());
		assertNotNull(execute(search("milestones -> " + script(COMMAND + "/confirm/@expr")), List.of(_m1, _m2)));

		change("milestones -> " + script(COMMAND + "/with-transaction/execute-script/function") + ".delete()",
			List.of(_m2, _m1));

		assertFalse(_m1.tValid());
		assertEquals(3, tickets(_m2).size());
	}

	/** A name entered in a row that another stored milestone has warns, but is no error. */
	public void testNameWarning() {
		FormValidationModel validation = new FormValidationModel();
		TLObjectOverlay m1 = new TLObjectOverlay(_m1);
		TLObjectOverlay m3 = new TLObjectOverlay(_m3);
		validation.addOverlay(m1, _m1);
		validation.addOverlay(m3, _m3);
		assertWarnings(0, validation, m1);

		rename(validation, m3, "M1");
		assertWarnings(1, validation, m3);

		rename(validation, m3, "M4");
		assertWarnings(0, validation, m3);

		rename(validation, m3, "M2");
		assertWarnings(1, validation, m3);
	}

	private static void rename(FormValidationModel validation, TLObjectOverlay milestone, String name) {
		milestone.tUpdateByName(NAME, name);
		validation.onValueChanged(milestone, milestone.tType().getPart(NAME));
	}

	private static void assertWarnings(int expected, FormValidationModel validation, TLObjectOverlay milestone) {
		ValidationResult result = validation.getValidation(milestone, milestone.tType().getPart(NAME));
		assertTrue("The name is no error.", result.isValid());
		List<ResKey> warnings = result.getWarnings();
		assertEquals(expected, warnings.size());
		for (ResKey warning : warnings) {
			assertEquals("demo.milestone.warning.nameInUse", warning.plain().getKey());
		}
	}

	private static Collection<?> tickets(TLObject milestone) {
		return (Collection<?>) milestone.tValueByName(TICKETS);
	}

	private TLObject milestone(String name) throws Exception {
		return (TLObject) execute(search("name -> all(`" + MILESTONE + "`).filter(m -> $m.get(`" + MILESTONE
			+ "#name`) == $name).singleElement()"), name);
	}

	/** The script at the given place of the shipped view. */
	private static String script(String xpath) throws Exception {
		try (InputStream in = FileManager.getInstance().getStream(ViewLoader.fullPath(VIEW))) {
			Document view = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in);
			String result = XPathFactory.newInstance().newXPath().evaluate(xpath, view);
			assertFalse("No script at: " + xpath, result.isBlank());
			return result;
		}
	}

	private void change(String script, Object argument) throws Exception {
		try (Transaction tx = kb().beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			execute(search(script), argument);
			tx.commit();
		}
	}

	public static Test suite() {
		return suite(TestMergeMilestones.class);
	}

}
