/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.binary;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.knowledge.wrap.person.TestPerson;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.base.services.InitialRolesManager;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.UpdateEvent;
import com.top_logic.knowledge.service.UpdateListener;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.manager.AccessManager;

/**
 * Tests that the TL-Script function <code>instanceExport()</code> writes only what the current user
 * may read, and that <code>instanceImport()</code> with update keeps what such an export left out.
 *
 * <p>
 * The {@link #_writer} reads and writes the {@link #_dossier} and its parts, except the attributes
 * whose value is {@link #SECRET}, and does not see a page of type {@link #HIDDEN_PAGE}, nor the
 * {@link #_hidden} dossier.
 * </p>
 *
 * @see DataFormatFunctions#instanceExport
 */
@SuppressWarnings("javadoc")
public class TestInstanceExportSecurity extends AbstractSearchExpressionTest {

	private static final String MODULE = "TestTLScriptSecurity";

	private static final String DOSSIER = MODULE + ":Dossier";

	private static final String CODED_DOSSIER = MODULE + ":CodedDossier";

	private static final String PAGE = MODULE + ":Page";

	private static final String HIDDEN_PAGE = MODULE + ":HiddenPage";

	private static final String SHEET = MODULE + ":Sheet";

	private static final String PROJECT = MODULE + ":Project";

	private static final String NAME = "name";

	private static final String REMARK = "remark";

	private static final String COMMENT = "comment";

	private static final String PAGES = "pages";

	private static final String SHEETS = "sheets";

	private static final String RELATED = "related";

	private static final String OTHERS = "others";

	private static final String EXPORT = "x -> $x.instanceExport(excludes: [`tl.accounts:Person`])";

	private static final String UPDATE = "file -> $file.instanceImport(update: true)";

	/** Part of each value that only administrators see. */
	private static final String SECRET = "TOPSECRET";

	private final Map<ObjectKey, KnowledgeItem> _toDelete = new HashMap<>();

	private final UpdateListener _creationListener = new UpdateListener() {
		@Override
		public void notifyUpdate(KnowledgeBase sender, UpdateEvent event) {
			_toDelete.putAll(event.getCreatedObjects());
			_toDelete.keySet().removeAll(event.getDeletedObjectKeys());
		}
	};

	private Person _writer;

	private TLObject _dossier;

	private TLObject _page;

	private TLObject _hiddenPage;

	private TLObject _visible;

	private TLObject _hidden;

	@Override
	protected boolean checksSecurity() {
		return true;
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		kb().addUpdateListener(_creationListener);
		try (Transaction tx = begin()) {
			_writer = TestPerson.createPerson("exportSecWriter");
			_page = create(PAGE, "first");
			_page.tUpdateByName(REMARK, SECRET + "-remark");
			_hiddenPage = create(HIDDEN_PAGE, SECRET + "-page");
			_visible = create(DOSSIER, "visible");
			_visible.tUpdateByName("writer", _writer);
			_hidden = create(DOSSIER, SECRET + "-dossier");
			_dossier = create(DOSSIER, "dossier");
			_dossier.tUpdateByName("writer", _writer);
			// May write the verdict of a page, too.
			_dossier.tUpdateByName("accountB", _writer);
			_dossier.tUpdateByName(PAGES, list(_hiddenPage, _page));
			_dossier.tUpdateByName(RELATED, _hidden);
			_dossier.tUpdateByName(OTHERS, list(_hidden, _visible));
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		kb().removeUpdateListener(_creationListener);
		try (Transaction tx = begin()) {
			KBUtils.deleteAllKI(_toDelete.values().iterator());
			tx.commit();
		}
		_toDelete.clear();
		super.tearDown();
	}

	/** An attribute the user may not read is missing, also if the object itself is readable. */
	public void testUnreadableAttribute() throws Exception {
		TLObject project;
		try (Transaction tx = begin()) {
			project = create(PROJECT, "project");
			project.tUpdateByName("confidential", SECRET);
			project.tUpdateByName("readerAccount", _writer);
			tx.commit();
		}
		becomeUser(_writer);
		String file = export(EXPORT, project);
		assertHidden(file);
		assertContains("name=\"name\" value=\"project\"", file);
		assertFalse(file, file.contains("confidential"));

		becomeUser(root());
		assertContains(SECRET, export(EXPORT, project));
	}

	/** Objects the user may not discover are missing as exported object, as part and as target. */
	public void testUndiscoverableObjects() throws Exception {
		becomeUser(_writer);
		String file = export(EXPORT, _dossier);
		assertHidden(file);
		assertContains("global-id=\"first\"", file);
		assertContains("\"visible\"", file);
		assertFalse(file, file.contains(HIDDEN_PAGE));
		assertFalse("Must not be described as empty: " + file, file.contains("name=\"" + RELATED + "\""));

		assertFalse(export(EXPORT, _hidden).contains("<object "));
	}

	/** An administrator and a script without security export everything. */
	public void testUnrestricted() throws Exception {
		becomeUser(root());
		assertComplete(export(EXPORT, _dossier));

		becomeUser(_writer);
		QueryExecutor script = QueryExecutor.compile(search(EXPORT));
		script.disableSecurity();
		assertComplete(text((BinaryDataSource) script.execute(_dossier)));
	}

	private static void assertComplete(String file) {
		assertContains(SECRET + "-remark", file);
		assertContains(SECRET + "-page", file);
		assertContains("name=\"" + RELATED + "\"", file);
	}

	/** What the export left out stays when the same user imports the file again. */
	public void testRoundTrip() throws Exception {
		becomeUser(_writer);
		String file = export(EXPORT, _dossier);
		update(file.replace("value=\"dossier\"", "value=\"changed\""));

		assertEquals("changed", _dossier.tValueByName(NAME));
		assertUnchangedReferences();
	}

	/** Emptying the references removes only what the user sees. */
	public void testClearedReferences() throws Exception {
		becomeUser(_writer);
		update("<objects><object type='" + DOSSIER + "' global-id='dossier'><attribute name='" + PAGES
			+ "'/><attribute name='" + RELATED + "'/><attribute name='" + OTHERS + "'/></object></objects>");

		assertEquals(list(_hiddenPage), values(PAGES));
		assertEquals(_hidden, _dossier.tValueByName(RELATED));
		assertEquals(list(_hidden), values(OTHERS));
		assertFalse(_page.tValid());
	}

	/** A hidden part with the key of a visible one does not disturb the association. */
	public void testHiddenPartWithSameKey() throws Exception {
		try (Transaction tx = begin()) {
			_hiddenPage.tUpdateByName(NAME, "first");
			TLObject other = create(HIDDEN_PAGE, "first");
			_dossier.tUpdateByName(PAGES, list(_hiddenPage, _page, other));
			tx.commit();
		}
		List<Object> before = values(PAGES);
		becomeUser(_writer);
		update(export(EXPORT, _dossier));
		assertEquals(before, values(PAGES));
	}

	/** A file that guesses the key of a hidden part describes a new one, as with an unknown key. */
	public void testGuessedKeyOfHiddenPart() throws Exception {
		becomeUser(_writer);
		for (String key : List.of(SECRET + "-page", "unknown")) {
			int before = values(PAGES).size();
			update("<objects><object type='" + DOSSIER + "' global-id='dossier'><attribute name='" + PAGES
				+ "'><object type='" + HIDDEN_PAGE + "' global-id='" + key + "'><attribute name='" + NAME
				+ "' value='changed'/></object><global-ref kind='" + PAGE + "' id='first'/></attribute></object></objects>");

			assertEquals(before + 1, values(PAGES).size());
			assertEquals(SECRET + "-page", _hiddenPage.tValueByName(NAME));
			assertTrue(values(PAGES).contains(_hiddenPage));
		}
	}

	/**
	 * A part without key would be replaced by a new one, which cannot have the values the user does not
	 * see.
	 */
	public void testPartWithoutKey() throws Exception {
		TLObject sheet;
		try (Transaction tx = begin()) {
			sheet = create(SHEET, "sheet");
			sheet.tUpdateByName(COMMENT, SECRET);
			_dossier.tUpdateByName(SHEETS, list(sheet));
			tx.commit();
		}
		becomeUser(_writer);
		String file = export(EXPORT, _dossier);
		assertHidden(file);
		try {
			update(file);
			fail("The part must not be replaced.");
		} catch (I18NRuntimeException ex) {
			String message = messages(ex);
			assertContains("cannot be replaced", message);
			assertHidden(message);
		}
		assertEquals(list(sheet), values(SHEETS));
		assertEquals(SECRET, sheet.tValueByName(COMMENT));

		// Without the reference, or removing the part on purpose, the import succeeds.
		update(export("x -> $x.instanceExport(excludes: [`tl.accounts:Person`, `" + DOSSIER + "#" + SHEETS + "`])", _dossier));
		assertEquals(list(sheet), values(SHEETS));
		update("<objects><object type='" + DOSSIER + "' global-id='dossier'><attribute name='" + SHEETS
			+ "'/></object></objects>");
		assertEquals(list(), values(SHEETS));

		becomeUser(root());
		update(export(EXPORT, _dossier));
	}

	/** A key the user may not read is not written, and references to such an object stay. */
	public void testUnreadableKey() throws Exception {
		TLObject coded;
		try (Transaction tx = begin()) {
			coded = create(CODED_DOSSIER, "coded");
			coded.tUpdateByName("code", SECRET + "-code");
			coded.tUpdateByName("writer", _writer);
			_dossier.tUpdateByName(RELATED, coded);
			_dossier.tUpdateByName(OTHERS, list(coded, _visible, _hidden));
			tx.commit();
		}
		becomeUser(_writer);
		String file = export(EXPORT, _dossier);
		assertHidden(file);
		assertFalse(file, file.contains("name=\"" + RELATED + "\""));
		assertHidden(export(EXPORT, coded));
		// Part of the same export, the object can be referred to.
		String both = export(EXPORT, list(_dossier, coded));
		assertHidden(both);
		assertContains("name=\"" + RELATED + "\"", both);

		update(file);
		assertEquals(coded, _dossier.tValueByName(RELATED));
		assertEquals(list(coded, _visible, _hidden), values(OTHERS));

		becomeUser(root());
		assertContains(SECRET + "-code", export(EXPORT, _dossier));
	}

	/** The other functions that write a text or a file take no value from an object. */
	public void testOtherFormats() throws Exception {
		becomeUser(_writer);
		String remark = "`" + PAGE + "#" + REMARK + "`";
		for (String script : List.of(
			"x -> $x.toJson()",
			"x -> {'object': $x, 'pages': $x.get(`" + DOSSIER + "#" + PAGES + "`)}.toJson()",
			"x -> {'remark': $x.get(`" + DOSSIER + "#" + PAGES + "`).firstElement().get(" + remark + ")}.toJson()",
			"x -> toString(excelFile([excelSheet([[$x, $x.get(`" + DOSSIER + "#" + PAGES + "`), $x.get(`" + DOSSIER
				+ "#" + RELATED + "`), $x.get(`" + DOSSIER + "#" + PAGES + "`).firstElement().get(" + remark
				+ ")]])]).parseExcel(raw: true))",
			"x -> toString(excelFile([excelSheet([[$x, $x.get(`" + DOSSIER + "#" + PAGES + "`), $x.get(`" + DOSSIER
				+ "#" + RELATED + "`)]])]).parseExcel(raw: true))",
			"x -> toString($x, $x.get(`" + DOSSIER + "#" + PAGES + "`), $x.get(`" + DOSSIER + "#" + RELATED + "`))")) {
			String result;
			try {
				result = String.valueOf(execute(search(script), _dossier));
			} catch (ReadDenied ex) {
				result = "denied";
			} catch (I18NRuntimeException ex) {
				result = messages(ex);
			}
			assertHidden(result);
		}
	}

	private void assertUnchangedReferences() {
		assertEquals(list(_hiddenPage, _page), values(PAGES));
		assertEquals(SECRET + "-remark", _page.tValueByName(REMARK));
		assertEquals(_hidden, _dossier.tValueByName(RELATED));
		assertEquals(list(_hidden, _visible), values(OTHERS));
	}

	private List<Object> values(String attribute) {
		return new ArrayList<>((Collection<?>) _dossier.tValueByName(attribute));
	}

	private static void assertHidden(String text) {
		assertFalse(text, text.contains(SECRET));
	}

	private static String messages(Throwable failure) {
		StringBuilder result = new StringBuilder();
		for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
			if (cause instanceof I18NRuntimeException ex) {
				result.append(ResourcesModule.getInstance().getLogBundle().getString(ex.getErrorKey())).append('\n');
			}
		}
		return result.toString();
	}

	private static String export(String script, Object objects) throws Exception {
		return text((BinaryDataSource) execute(search(script), objects));
	}

	/** The exported file with a single blank for each line break and indentation. */
	private static String text(BinaryDataSource data) throws IOException {
		try (InputStream in = data.toData().getStream()) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8).replaceAll("\\s+", " ");
		}
	}

	private static void update(String xml) throws Exception {
		BinaryData file =
			BinaryDataFactory.createBinaryData(xml.getBytes(StandardCharsets.UTF_8), "text/xml", "test.objects.xml");
		try (Transaction tx = begin()) {
			execute(search(UPDATE), file);
			tx.commit();
		}
	}

	private static Person root() {
		return PersonManager.getManager().getRoot();
	}

	private static Transaction begin() {
		return kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE);
	}

	private static TLObject create(String type, String name) {
		TLObject result =
			DynamicModelService.getFactoryFor(MODULE).createObject((TLClass) TLModelUtil.findType(type));
		result.tUpdateByName(NAME, name);
		return result;
	}

	public static Test suite() {
		return suite(TestInstanceExportSecurity.class,
			AccessManager.Module.INSTANCE,
			TLSecurityDeviceManager.Module.INSTANCE,
			InitialRolesManager.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE);
	}

}
