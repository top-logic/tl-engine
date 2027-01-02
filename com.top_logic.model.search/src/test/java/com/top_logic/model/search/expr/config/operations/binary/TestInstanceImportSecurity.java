/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.binary;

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
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.element.meta.MetaElementUtil;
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
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.manager.AccessManager;

/**
 * Tests that the TL-Script function <code>instanceImport()</code> creates, changes and deletes only
 * what the current user may.
 *
 * <p>
 * The {@link #_writer} may write the {@link #_dossier} and its pages. The verdict of a page needs the
 * role of the {@link #_keeper} in addition. The {@link #_other} has no role at all.
 * </p>
 *
 * @see DataFormatFunctions#instanceImport
 */
@SuppressWarnings("javadoc")
public class TestInstanceImportSecurity extends AbstractSearchExpressionTest {

	private static final String MODULE = "TestTLScriptSecurity";

	private static final String DOSSIER = MODULE + ":Dossier";

	private static final String PAGE = MODULE + ":Page";

	private static final String LOCKED_PAGE = MODULE + ":LockedPage";

	private static final String UNSECURED = MODULE + ":UnsecuredData";

	private static final String NAME = "name";

	private static final String VERDICT = "verdict";

	private static final String PAGES = "pages";

	private static final String RELATED = "related";

	private static final String IMPORT = "file -> $file.instanceImport()";

	private static final String UPDATE = "file -> $file.instanceImport(update: true)";

	/** Name of an object that only administrators see. */
	private static final String HIDDEN = "hiddenDossier";

	private final Map<ObjectKey, KnowledgeItem> _toDelete = new HashMap<>();

	private final UpdateListener _creationListener = new UpdateListener() {
		@Override
		public void notifyUpdate(KnowledgeBase sender, UpdateEvent event) {
			_toDelete.putAll(event.getCreatedObjects());
			_toDelete.keySet().removeAll(event.getDeletedObjectKeys());
		}
	};

	private Person _writer;

	private Person _keeper;

	private Person _other;

	private TLObject _dossier;

	private TLObject _page;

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
			_writer = TestPerson.createPerson("importSecWriter");
			_keeper = TestPerson.createPerson("importSecKeeper");
			_other = TestPerson.createPerson("importSecOther");
			_page = create(PAGE, "first");
			_dossier = create(DOSSIER, "dossier");
			_dossier.tUpdateByName("writer", _writer);
			_dossier.tUpdateByName("accountB", _keeper);
			_dossier.tUpdateByName(PAGES, list(_page));
			_hidden = create(DOSSIER, HIDDEN);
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

	/** A new object needs the right to create it. */
	public void testCreate() throws Exception {
		becomeUser(_writer);
		String file = object(DOSSIER, "new", value(NAME, "new"));
		assertRefused(IMPORT, file, "not allowed to create");
		assertEquals(2, all(DOSSIER).size());

		assertEquals(1, run(IMPORT, object(UNSECURED, null, value("data", "x"))).size());

		becomeUser(PersonManager.getManager().getRoot());
		assertEquals(1, run(IMPORT, file).size());
		assertEquals(3, all(DOSSIER).size());
	}

	/** A changed value needs the right to write it. */
	public void testUpdate() throws Exception {
		String file = object(DOSSIER, "dossier", value(NAME, "changed"));
		becomeUser(_keeper);
		assertRefused(UPDATE, file, "not allowed to modify");
		assertEquals("dossier", _dossier.tValueByName(NAME));

		becomeUser(_writer);
		assertEquals(list(_dossier), run(UPDATE, file));
		assertEquals("changed", _dossier.tValueByName(NAME));
	}

	/** The right to write a value of a new part is the one in its container. */
	public void testInitialValueOfPart() throws Exception {
		String page = object(PAGE, "second", value(NAME, "second"));
		String judged = object(PAGE, "third", value(NAME, "third"), value(VERDICT, "good"));

		becomeUser(_other);
		assertRefused(UPDATE, pages(page), "not allowed to modify");

		becomeUser(_writer);
		assertRefused(UPDATE, pages(judged), "Verdict");
		assertEquals(list(_page), pages());

		run(UPDATE, pages(object(PAGE, "first"), page));
		assertEquals(2, pages().size());

		try (Transaction tx = begin()) {
			_dossier.tUpdateByName("accountB", _writer);
			tx.commit();
		}
		run(UPDATE, pages(object(PAGE, "first"), page, judged));
		assertEquals("good", pages().get(2).tValueByName(VERDICT));
	}

	/** A part missing in the file is deleted, which needs the right to delete it. */
	public void testDelete() throws Exception {
		TLObject locked;
		try (Transaction tx = begin()) {
			locked = create(LOCKED_PAGE, "locked");
			_dossier.tUpdateByName(PAGES, list(_page, locked));
			tx.commit();
		}
		becomeUser(_writer);
		assertRefused(UPDATE, pages(object(PAGE, "first")), "not allowed to delete");
		assertEquals(list(_page, locked), pages());

		run(UPDATE, pages(object(LOCKED_PAGE, "locked")));
		assertEquals(list(locked), pages());
		assertFalse(_page.tValid());
	}

	/** An object the user may not discover cannot be referred to, and nothing tells its label. */
	public void testUndiscoverableTarget() throws Exception {
		String file = object(DOSSIER, "dossier",
			"<attribute name='" + RELATED + "'>" + object(DOSSIER, HIDDEN) + "</attribute>");
		becomeUser(_writer);
		assertHidden(assertRefused(UPDATE, file, "Related"));
		assertNull(_dossier.tValueByName(RELATED));

		becomeUser(PersonManager.getManager().getRoot());
		run(UPDATE, file);
		assertEquals(_hidden, _dossier.tValueByName(RELATED));
	}

	/** An existing object the user may not discover is neither delivered nor changed nor named. */
	public void testUndiscoverableObject() throws Exception {
		String file = object(DOSSIER, HIDDEN, value(NAME, "changed"));
		becomeUser(_writer);
		assertEquals(list(), run(IMPORT, file));

		assertHidden(assertRefused(UPDATE, file, "not allowed to modify"));
		assertEquals(HIDDEN, _hidden.tValueByName(NAME));
	}

	/** The file cannot switch off the access checks of the scripts it contains. */
	public void testResolverInFile() throws Exception {
		String rename = "all(`" + DOSSIER + "`).map(d -> $d.set(`" + DOSSIER + "#name`, 'renamed'))";
		String file = "<resolvers><resolver type='" + PAGE + "'>"
			+ "<impl without-security='true' build-id=\"page -> 'x'\""
			+ " resolve=\"context -> kind -> id -> { " + rename + "; null; }\"/>"
			+ "</resolver></resolvers>" + object(PAGE, "x");

		becomeUser(_other);
		run(IMPORT, file);
		assertEquals(HIDDEN, _hidden.tValueByName(NAME));
		assertEquals("dossier", _dossier.tValueByName(NAME));

		becomeUser(PersonManager.getManager().getRoot());
		run(IMPORT, file);
		assertEquals("renamed", _hidden.tValueByName(NAME));
	}

	/** Without security, the import is not restricted. */
	public void testWithoutSecurity() throws Exception {
		becomeUser(_other);
		QueryExecutor script = QueryExecutor.compile(search(UPDATE));
		script.disableSecurity();
		try (Transaction tx = begin()) {
			script.execute(file(object(DOSSIER, "dossier", value(NAME, "changed")), object(DOSSIER, "new", value(NAME, "new"))));
			tx.commit();
		}
		assertEquals("changed", _dossier.tValueByName(NAME));
		assertEquals(3, all(DOSSIER).size());
	}

	/** A transient object is not stored, everybody may create it. */
	public void testTransient() throws Exception {
		becomeUser(_other);
		List<TLObject> result =
			run("file -> $file.instanceImport(transient: true)", object(DOSSIER, null, value(NAME, "new")));
		assertTrue(result.get(0).tTransient());
		assertEquals("new", result.get(0).tValueByName(NAME));
	}

	private static void assertHidden(String message) {
		assertFalse(message, message.contains(HIDDEN));
	}

	private String assertRefused(String script, String file, String expected) throws Exception {
		try {
			run(script, file);
		} catch (I18NRuntimeException ex) {
			StringBuilder message = new StringBuilder();
			for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
				if (cause instanceof I18NRuntimeException failure) {
					message.append(text(failure.getErrorKey())).append('\n');
				}
			}
			assertTrue(message.toString(), message.toString().contains(expected));
			return message.toString();
		}
		throw new AssertionError("The import must be refused: " + file);
	}

	private static String text(ResKey key) {
		return ResourcesModule.getInstance().getLogBundle().getString(key);
	}

	private static List<TLObject> run(String script, String objects) throws Exception {
		try (Transaction tx = begin()) {
			List<TLObject> result = objects(execute(search(script), file(objects)));
			tx.commit();
			return result;
		}
	}

	private static Transaction begin() {
		return kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE);
	}

	private static TLObject create(String type, String name) {
		TLObject result = DynamicModelService.getFactoryFor(MODULE).createObject(type(type));
		result.tUpdateByName(NAME, name);
		return result;
	}

	private static TLClass type(String name) {
		return (TLClass) TLModelUtil.findType(name);
	}

	private List<TLObject> pages() {
		return objects(_dossier.tValueByName(PAGES));
	}

	private static List<TLObject> objects(Object value) {
		List<TLObject> result = new ArrayList<>();
		for (Object element : (Collection<?>) value) {
			result.add((TLObject) element);
		}
		return result;
	}

	private static List<TLObject> all(String type) {
		return MetaElementUtil.getAllInstancesOf(type(type), TLObject.class);
	}

	private static BinaryData file(String... objects) {
		String xml = "<objects>" + String.join("", objects) + "</objects>";
		return BinaryDataFactory.createBinaryData(xml.getBytes(StandardCharsets.UTF_8), "text/xml", "test.objects.xml");
	}

	/** The description of the dossier with the given pages. */
	private static String pages(String... pages) {
		return object(DOSSIER, "dossier", "<attribute name='" + PAGES + "'>" + String.join("", pages) + "</attribute>");
	}

	private static String object(String type, String globalId, String... attributes) {
		return "<object type='" + type + "'" + (globalId == null ? "" : " global-id='" + globalId + "'") + ">"
			+ String.join("", attributes) + "</object>";
	}

	private static String value(String attribute, String value) {
		return "<attribute name='" + attribute + "' value='" + value + "'/>";
	}

	public static Test suite() {
		return suite(TestInstanceImportSecurity.class,
			AccessManager.Module.INSTANCE,
			TLSecurityDeviceManager.Module.INSTANCE,
			InitialRolesManager.Module.INSTANCE,
			SecurityConfigurationService.Module.INSTANCE);
	}

}
