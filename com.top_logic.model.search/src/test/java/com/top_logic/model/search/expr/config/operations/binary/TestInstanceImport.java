/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.binary;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.basic.ThreadContextSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.io.binary.ClassRelativeBinaryContent;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Tests the TL-Script function <code>instanceImport()</code> for objects that already exist.
 *
 * @see DataFormatFunctions#instanceImport
 */
@SuppressWarnings("javadoc")
public class TestInstanceImport extends AbstractSearchExpressionTest {

	private static final String PROJECT = "testInstanceImport:Project";

	private static final String MILESTONE = "testInstanceImport:Milestone";

	private TLObject _project;

	private List<TLObject> _milestones;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_project = run("file -> $file.instanceImport()",
			file(project("Apollo", "Draft", milestone("Design"), milestone("Test")))).get(0);
		_milestones = milestones();
	}

	@Override
	protected void tearDown() throws Exception {
		try (Transaction tx = begin()) {
			for (TLObject project : all(PROJECT)) {
				project.tDelete();
			}
			tx.commit();
		}
		super.tearDown();
	}

	public void testUpdate() throws Exception {
		List<TLObject> result = run("file -> $file.instanceImport(update: true)",
			file(project("Apollo", "Approved", milestone("Test"), milestone("Release"))));

		assertEquals(list(_project), result);
		assertEquals("Approved", _project.tValueByName("note"));
		assertEquals(list("Test", "Release"), names(milestones()));
		assertSame(_milestones.get(1), milestones().get(0));
		assertFalse(_milestones.get(0).tValid());
		assertEquals(2, all(MILESTONE).size());
	}

	public void testNoUpdateByDefault() throws Exception {
		BinaryData file = file(project("Apollo", "Approved", milestone("Release")));

		for (String script : List.of(
			"file -> $file.instanceImport()",
			"file -> $file.instanceImport(update: false)",
			"file -> instanceImport($file, false, 'context')")) {
			assertEquals(list(_project), run(script, file));
			assertUnchanged();
		}
	}

	/** The argument <code>update</code> follows the other arguments. */
	public void testPositionalArguments() throws Exception {
		run("file -> instanceImport($file, false, null, true)", file(project("Apollo", "Approved")));

		assertEquals("Approved", _project.tValueByName("note"));
	}

	public void testEditExportedFile() throws Exception {
		BinaryDataSource export = (BinaryDataSource) execute(
			search("all(`testInstanceImport:Project`).instanceExport(name: 'projects.objects.xml')"));
		String xml = new String(StreamUtilities.readStreamContents(export.toData()), StandardCharsets.UTF_8);
		String edited = xml
			.replace("value=\"Draft\"", "value=\"Approved\"")
			.replace("value=\"Design\"", "value=\"Concept\"");
		assertTrue(xml, edited.contains("Approved") && edited.contains("Concept"));

		assertEquals(list(_project), run("file -> $file.instanceImport(update: true)", data(edited)));

		assertEquals("Approved", _project.tValueByName("note"));
		assertEquals(_milestones, milestones());
		assertEquals(list("Concept", "Test"), names(_milestones));
		assertEquals(2, all(MILESTONE).size());
	}

	public void testTransientUpdateIsRejected() throws Exception {
		BinaryData file = file(project("Apollo", "Approved"));
		try {
			run("file -> $file.instanceImport(transient: true, update: true)", file);
			fail("Must reject updating existing objects in a transient import.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_INSTANCE_IMPORT_TRANSIENT_UPDATE, ex.getErrorKey());
		}
		assertUnchanged();
	}

	/** An ambiguous key is only a warning. */
	public void testWarningDoesNotAbort() throws Exception {
		run("file -> $file.instanceImport(update: true)",
			file(project("Apollo", "Approved", milestone("Design"), milestone("Design"), milestone("Test"))));

		assertEquals("Approved", _project.tValueByName("note"));
		assertEquals(list("Design", "Design", "Test"), names(milestones()));
		assertFalse(_milestones.get(0).tValid());
		assertSame(_milestones.get(1), milestones().get(2));
	}

	/** An error in the last object reverts the changes of the objects before it. */
	public void testErrorRevertsImport() throws Exception {
		BinaryData file = file(
			project("Apollo", "Approved", milestone("Release")),
			"<object id='x' type='" + PROJECT + "' global-id='Other'>"
				+ "<attribute name='noSuchAttribute' value='x'/></object>");
		try {
			run("file -> $file.instanceImport(update: true)", file);
			fail("Must report the unknown attribute.");
		} catch (I18NRuntimeException ex) {
			assertEquals(I18NConstants.INSTANCE_IMPORT_FAILED__FILE, ex.getErrorKey().plain());
		}
		assertUnchanged();
	}

	private void assertUnchanged() {
		assertEquals(list(_project), all(PROJECT));
		assertEquals("Draft", _project.tValueByName("note"));
		assertEquals(_milestones, milestones());
		assertEquals(list("Design", "Test"), names(_milestones));
		assertEquals(toSet(_milestones), toSet(all(MILESTONE)));
	}

	/** Executes the given script in a transaction that is committed unless the script fails. */
	private static List<TLObject> run(String script, BinaryData file) throws Exception {
		try (Transaction tx = begin()) {
			List<TLObject> result = objects(execute(search(script), file));
			tx.commit();
			return result;
		}
	}

	private static Transaction begin() {
		return kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE);
	}

	private List<TLObject> milestones() {
		return objects(_project.tValueByName("milestones"));
	}

	private static List<TLObject> objects(Object value) {
		List<TLObject> result = new ArrayList<>();
		for (Object element : (Collection<?>) value) {
			result.add((TLObject) element);
		}
		return result;
	}

	private static List<Object> names(List<TLObject> objects) {
		return objects.stream().map(o -> o.tValueByName("name")).toList();
	}

	private static List<TLObject> all(String type) {
		return MetaElementUtil.getAllInstancesOf((TLClass) TLModelUtil.findType(model(), type), TLObject.class);
	}

	private static BinaryData file(String... objects) {
		return data("<objects>" + String.join("", objects) + "</objects>");
	}

	private static BinaryData data(String xml) {
		return BinaryDataFactory.createBinaryData(xml.getBytes(StandardCharsets.UTF_8), "text/xml",
			"projects.objects.xml");
	}

	private static String project(String name, String note, String... milestones) {
		return "<object type='" + PROJECT + "' global-id='" + name + "'>"
			+ "<attribute name='name' value='" + name + "'/>"
			+ "<attribute name='note' value='" + note + "'/>"
			+ "<attribute name='milestones'>" + String.join("", milestones) + "</attribute>"
			+ "</object>";
	}

	private static String milestone(String name) {
		return "<object type='" + MILESTONE + "' global-id='" + name + "'>"
			+ "<attribute name='name' value='" + name + "'/>"
			+ "</object>";
	}

	/**
	 * Adds the test model to the application model.
	 */
	private static Test setupModel(Test test) {
		return new ThreadContextSetup(test) {
			@Override
			protected void doSetUp() throws Exception {
				try (Transaction tx = PersistencyLayer.getKnowledgeBase()
					.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
					DynamicModelService.extendModel(new AssertProtocol(), ModelService.getApplicationModel(),
						ModelService.getInstance().getFactory(),
						ClassRelativeBinaryContent.withSuffix(TestInstanceImport.class, "model.xml"));
					tx.commit();
				}
			}

			@Override
			protected void doTearDown() throws Exception {
				// The model stays in the knowledge base of the test.
			}
		};
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(TestInstanceImport.class,
			ServiceTestSetup.createStarterFactoryForModules(
				(testCase, suiteName) -> {
					TestSuite suite = new TestSuite(testCase);
					suite.setName(suiteName);
					return setupModel(suite);
				},
				getModules()));
	}

}
