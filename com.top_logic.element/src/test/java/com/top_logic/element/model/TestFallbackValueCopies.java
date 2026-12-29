/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import junit.framework.Test;

import test.com.top_logic.element.meta.TestWithModelExtension;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.element.changelog.ChangeLogBuilder;
import com.top_logic.element.changelog.ChangeSetReverter;
import com.top_logic.element.changelog.model.ChangeSet;
import com.top_logic.element.meta.AttributeWithFallbackStorage;
import com.top_logic.element.meta.MetaElementUtil;
import com.top_logic.element.model.copy.CopyOperation;
import com.top_logic.knowledge.service.HistoryManager;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.Wrapper;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.instance.exporter.XMLInstanceExporter;
import com.top_logic.model.instance.importer.XMLInstanceImporter;
import com.top_logic.model.instance.importer.schema.ObjectConf;
import com.top_logic.model.instance.importer.schema.ObjectsConf;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Test that an operation transferring all values of an object leaves an inherited value of an
 * attribute with {@link AttributeWithFallbackStorage} inherited, whatever the order is in which the
 * type declares the attribute, its storage attribute and its fallback attribute.
 */
@SuppressWarnings("javadoc")
public class TestFallbackValueCopies extends TestWithModelExtension {

	private static final String MODULE = TestFallbackValueCopies.class.getName();

	private static final String HOLDER = "Holder";

	private static final String TARGET = "Target";

	private static final String STORAGE = "Storage";

	private static final String FALLBACK = "Fallback";

	/** Declared after its storage attribute. */
	private static final String FIRST = "first";

	/** Declared before its storage attribute. */
	private static final String LAST = "last";

	/** Its storage attribute {@link #NESTED_STORAGE} has a fallback itself. */
	private static final String OUTER = "outer";

	private static final String NESTED_STORAGE = "nestedStorage";

	/** Prefix of the storage and the fallback attribute of {@link #NESTED_STORAGE}. */
	private static final String INNER = "inner";

	/** Multiple reference with fallback, declared like {@link #FIRST}. */
	private static final String REFS = "refs";

	private static final String LABEL = "label";

	private static final List<String> TEXTS = List.of(FIRST, LAST, INNER, OUTER);

	@Override
	protected void tearDown() throws Exception {
		List<TLObject> remaining = new ArrayList<>();
		remaining.addAll(MetaElementUtil.getAllDirectInstancesOf(type(HOLDER), TLObject.class));
		if (!remaining.isEmpty()) {
			delete(remaining.toArray(TLObject[]::new));
		}
		remaining = new ArrayList<>(MetaElementUtil.getAllDirectInstancesOf(type(TARGET), TLObject.class));
		if (!remaining.isEmpty()) {
			delete(remaining.toArray(TLObject[]::new));
		}
		super.tearDown();
	}

	public void testCopy() {
		assertInheriting(copy(inheriting(), CopyOperation.initial()));
		assertExplicit(copy(explicit(), CopyOperation.initial()));
	}

	/**
	 * The value a storage attribute inherits is not copied, if the attribute storing its own value
	 * is left out of the copy.
	 */
	public void testCopyWithoutInnerStorage() {
		TLObject copy = copy(inheriting(), CopyOperation.initial()
			.setFilter((part, value, context) -> !part.getName().equals(INNER + STORAGE)));
		assertInheriting(copy);
	}

	public void testCopyAttributes() {
		assertInheriting(copyAttributes(inheriting()));
		assertExplicit(copyAttributes(explicit()));
	}

	public void testRevertDeletion() {
		for (boolean explicit : new boolean[] { false, true }) {
			TLObject holder = explicit ? explicit() : inheriting();
			var id = holder.tIdLocal();
			delete(holder);
			revertLast();

			TLObject restored = MetaElementUtil.getAllDirectInstancesOf(type(HOLDER), TLObject.class).stream()
				.filter(object -> object.tIdLocal().equals(id)).findFirst().get();
			if (explicit) {
				assertExplicit(restored);
			} else {
				assertInheriting(restored);
			}
		}
	}

	public void testRevertUpdate() {
		TLObject holder = inheriting();
		inTransaction(() -> setExplicit(holder));
		assertExplicit(holder);
		revertLast();
		assertInheriting(holder);

		TLObject other = explicit();
		inTransaction(() -> {
			for (String text : List.of(FIRST, LAST, OUTER)) {
				other.tUpdateByName(text, null);
			}
		});
		assertInherited(other);
		revertLast();
		assertExplicit(other);
	}

	/**
	 * Reverting a change of the value a fallback attribute supplies does not touch the attribute
	 * inheriting it.
	 */
	public void testRevertFallbackChange() {
		TLObject holder = inheriting();
		inTransaction(() -> {
			for (String text : TEXTS) {
				holder.tUpdateByName(text + FALLBACK, "changed");
			}
		});
		revertLast();
		assertInheriting(holder);
	}

	public void testExportImport() {
		assertInheriting(importObject(export(inheriting())));
		assertExplicit(importObject(export(explicit())));
	}

	/**
	 * An excluded storage attribute takes neither the explicit value from the export, nor does the
	 * inherited value take its place.
	 */
	public void testExportWithoutStorage() {
		for (String excluded : List.of(FIRST + STORAGE, INNER + STORAGE)) {
			assertEquals(null, importObject(export(inheriting(), excluded)).tValueByName(excluded));
			assertEquals("own", importObject(export(explicit(), excluded)).tValueByName(excluded));
		}
	}

	/**
	 * A description of an object that names an attribute together with its storage attribute gives
	 * the value in force for the first one.
	 */
	public void testImportValueInForce() throws ConfigurationException {
		TLObject imported = importObject(description(
			value(FIRST + STORAGE, null) + value(FIRST, "inherited") + value(FIRST + FALLBACK, "inherited")
				+ value(LAST, "inherited") + value(LAST + STORAGE, null) + value(LAST + FALLBACK, "inherited")
				+ value(INNER + STORAGE, null) + value(NESTED_STORAGE, "inherited") + value(OUTER, "inherited")
				+ value(INNER + FALLBACK, "inherited")));
		for (String text : List.of(FIRST, LAST, INNER)) {
			assertNull(text, imported.tValueByName(text + STORAGE));
		}
		assertEquals("inherited", imported.tValueByName(OUTER));
	}

	/**
	 * A description of an object that names the attribute with fallback only gives its explicit
	 * value.
	 */
	public void testImportExplicitValue() throws ConfigurationException {
		TLObject imported = importObject(description(
			value(FIRST, "own") + value(LAST, "own") + value(OUTER, "own")));
		for (String text : List.of(FIRST, LAST, INNER)) {
			assertEquals(text, "own", imported.tValueByName(text + STORAGE));
		}
	}

	private static String description(String values) {
		return "<objects><object id=\"1\" type=\"" + MODULE + ":" + HOLDER + "\">" + values + "</object></objects>";
	}

	private static String value(String name, String value) {
		return "<attribute name=\"" + name + "\"" + (value == null ? "" : " value=\"" + value + "\"") + "/>";
	}

	private TLObject importObject(String xml) throws ConfigurationException {
		return importObject(XMLInstanceImporter.loadConfig(CharacterContents.newContent(xml, "objects.xml")));
	}

	private TLObject importObject(ObjectsConf objects) {
		BufferingProtocol log = new BufferingProtocol();
		XMLInstanceImporter importer =
			new XMLInstanceImporter(ModelService.getApplicationModel(), ModelService.getInstance().getFactory());
		importer.setLog(log.asI18NLog(ResourcesModule.getInstance().getBundle(ResourcesModule.getLogLocale())));
		inTransaction(() -> importer.importInstances(objects));
		assertEquals(List.of(), log.getErrors());
		return importer.getObject(((ObjectConf) objects.getObjects().get(0)).getId());
	}

	private static ObjectsConf export(TLObject object, String... excluded) {
		XMLInstanceExporter exporter = new XMLInstanceExporter();
		for (String part : excluded) {
			exporter.addExclude(type(HOLDER).getPartOrFail(part));
		}
		exporter.export(object);
		for (Object target : values(object, REFS + FALLBACK)) {
			exporter.export((TLObject) target);
		}
		return exporter.getExportConfig();
	}

	private TLObject copy(TLObject orig, CopyOperation operation) {
		TLObject[] result = new TLObject[1];
		inTransaction(() -> {
			result[0] = (TLObject) operation.copyReference(orig);
			operation.finish();
		});
		return result[0];
	}

	private TLObject copyAttributes(TLObject orig) {
		TLObject copy = create(HOLDER);
		inTransaction(() -> MetaElementUtil.copyMetaAttritutes((Wrapper) orig, (Wrapper) copy, List.of()));
		return copy;
	}

	private void revertLast() {
		HistoryManager history = _kb.getHistoryManager();
		long last = history.getLastRevision();
		ChangeSet change = new ChangeLogBuilder(_kb, ModelService.getApplicationModel()).build().stream()
			.filter(entry -> entry.getRevision().getCommitNumber() == last).findFirst().get();
		assertEquals(List.of(), ChangeSetReverter.revert(_kb, change, false));
	}

	/** An object with all fallback values, and no value of its own. */
	private TLObject inheriting() {
		TLObject result = create(HOLDER);
		inTransaction(() -> {
			for (String text : TEXTS) {
				result.tUpdateByName(text + FALLBACK, "inherited");
			}
			result.tUpdateByName(REFS + FALLBACK, Set.of(create(TARGET), create(TARGET)));
		});
		assertInheriting(result);
		return result;
	}

	/** An {@link #inheriting()} object whose attributes have an explicit value. */
	private TLObject explicit() {
		TLObject result = inheriting();
		inTransaction(() -> setExplicit(result));
		assertExplicit(result);
		return result;
	}

	private void setExplicit(TLObject object) {
		for (String text : List.of(FIRST, LAST, OUTER)) {
			object.tUpdateByName(text, "own");
		}
	}

	private static void assertInheriting(TLObject object) {
		assertInherited(object);
		assertEquals(2, values(object, REFS + FALLBACK).size());
		assertEquals(Set.of(), values(object, REFS + STORAGE));
		assertEquals(values(object, REFS + FALLBACK), values(object, REFS));
	}

	private static void assertInherited(TLObject object) {
		for (String text : List.of(FIRST, LAST, INNER)) {
			assertNull(text, object.tValueByName(text + STORAGE));
		}
		for (String text : List.of(FIRST, LAST, OUTER)) {
			assertEquals(text, "inherited", object.tValueByName(text));
		}
	}

	private static void assertExplicit(TLObject object) {
		for (String text : List.of(FIRST, LAST, INNER)) {
			assertEquals(text, "own", object.tValueByName(text + STORAGE));
			assertEquals(text, "inherited", object.tValueByName(text + FALLBACK));
		}
		for (String text : List.of(FIRST, LAST, OUTER)) {
			assertEquals(text, "own", object.tValueByName(text));
		}
	}

	private static Set<Object> values(TLObject object, String reference) {
		return new HashSet<>((Collection<?>) object.tValueByName(reference));
	}

	private void inTransaction(Runnable change) {
		try (Transaction tx = beginTX()) {
			change.run();
			tx.commit();
		}
	}

	private TLObject create(String type) {
		TLObject[] result = new TLObject[1];
		inTransaction(() -> {
			result[0] = DynamicModelService.getFactoryFor(MODULE).createObject(type(type));
			if (TARGET.equals(type)) {
				result[0].tUpdateByName(LABEL, "target");
			}
		});
		return result[0];
	}

	private static TLClass type(String name) {
		return (TLClass) TLModelUtil.findType(MODULE + TLModelUtil.QUALIFIED_NAME_SEPARATOR + name);
	}

	public static Test suite() {
		return suite(new ModelExtensionTestSetup(TestFallbackValueCopies.class));
	}

}
