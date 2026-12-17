/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.col.CloseableIterator;
import com.top_logic.basic.util.ResKeyTemplate;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.search.expr.I18NConstants;
import com.top_logic.model.util.TLModelI18N;
import com.top_logic.model.util.TLModelNamingConvention;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * Test for {@link TransientModuleFunctions}: the TL-Script function {@code modelInstantiateModule(...)}.
 */
@SuppressWarnings("javadoc")
public class TestTransientModuleFunctions extends AbstractSearchExpressionTest {

	private static final String MODULE = "modelInstantiateModule('"
		+ "<module name=\"test.report\">"
		+ "  <class name=\"Entry\">"
		+ "    <attributes>"
		+ "      <property name=\"name\" type=\"tl.core:String\"/>"
		+ "    </attributes>"
		+ "  </class>"
		+ "  <class name=\"Month\">"
		+ "    <annotations>"
		+ "      <i18n-key><value><en>Month</en><de>Monat</de></value></i18n-key>"
		+ "      <id-column value=\"name\"/>"
		+ "    </annotations>"
		+ "    <attributes>"
		+ "      <property name=\"name\" type=\"tl.core:String\"/>"
		+ "      <reference name=\"entries\" type=\"Entry\" multiple=\"true\" ordered=\"true\">"
		+ "        <annotations>"
		+ "          <i18n-key><value><en>Items</en><de>Posten</de></value></i18n-key>"
		+ "        </annotations>"
		+ "      </reference>"
		+ "      <reference name=\"owner\" type=\"tl.model:TLClass\"/>"
		+ "    </attributes>"
		+ "  </class>"
		+ "  <class name=\"Week\">"
		+ "    <generalizations>"
		+ "      <generalization type=\"Month\"/>"
		+ "    </generalizations>"
		+ "    <attributes>"
		+ "      <property name=\"number\" type=\"tl.core:Long\"/>"
		+ "    </attributes>"
		+ "  </class>"
		+ "</module>')";

	private static final String INSTANCES = "{"
		+ "module = " + MODULE + ";"
		+ "entry = $module.moduleType('Entry');"
		+ "month = $module.moduleType('Month');"
		+ "m = $month.new();"
		+ "$m.set($month.attribute('name'), '2026-07');"
		+ "$m.set($month.attribute('entries'), list('B', 'A', 'C').map(n -> {"
		+ "  e = new($entry); $e.set($entry.attribute('name'), $n); $e;}));"
		+ "list($m, $m.get($month.attribute('entries')).map(e -> $e.get($entry.attribute('name'))));"
		+ "}";

	public void testTypes() throws Exception {
		TLModule module = (TLModule) run(MODULE);

		assertEquals("test.report", module.getName());
		assertEquals(List.of("Entry", "Month", "Week"),
			module.getClasses().stream().map(TLClass::getName).toList());
		Map<String, TLType> types = types(module);
		TLClass month = (TLClass) types.get("Month");
		assertSame(module, month.getModule());
		assertNull("A transient module is not entered into the application model.",
			ModelService.getApplicationModel().getModule("test.report"));

		TLStructuredTypePart entries = month.getPart("entries");
		assertTrue(entries.isMultiple());
		assertTrue(entries.isOrdered());
		assertSame(types.get("Entry"), entries.getType());
		assertSame(TLModelUtil.findType("tl.core:String"), month.getPart("name").getType());
		assertSame("An attribute may refer to a type of the application.",
			TLModelUtil.findType("tl.model:TLClass"), month.getPart("owner").getType());
		assertTrue("A class without generalization does not extend tl.model:TLObject.",
			month.getGeneralizations().isEmpty());
	}

	public void testTypeByName() throws Exception {
		TLModule module = (TLModule) run(MODULE);

		assertSame(module.getType("Entry"), run("m -> $m.moduleType('Entry')", module));
		assertNull("No such type.", run("m -> $m.moduleType('Unknown')", module));
		assertNull("No module.", run("t -> $t.moduleType('Entry')", module.getType("Entry")));
		assertSame("Also a module of the application.", TLModelUtil.findType("tl.core:String"),
			run("m -> moduleType($m, 'String')", ModelService.getApplicationModel().getModule("tl.core")));
	}

	public void testGeneralizationWithinModule() throws Exception {
		Map<String, TLType> types = types((TLModule) run(MODULE));

		TLClass week = (TLClass) types.get("Week");
		assertEquals(List.of(types.get("Month")), week.getGeneralizations());
		assertNotNull("Inherited attribute.", week.getPart("entries"));
		assertNotNull(week.getPart("number"));
	}

	public void testInstances() throws Exception {
		List<?> result = (List<?>) run(INSTANCES);

		TLObject month = (TLObject) result.get(0);
		assertTrue(month.tTransient());
		assertEquals("2026-07", month.tValueByName("name"));
		assertEquals("The annotation id-column names the object.",
			"2026-07", MetaLabelProvider.INSTANCE.getLabel(month));
		assertEquals(List.of("B", "A", "C"), result.get(1));
	}

	public void testWithoutModifications() throws Exception {
		List<?> result = kb().withoutModifications(() -> {
			try {
				return (List<?>) run(INSTANCES);
			} catch (Exception ex) {
				throw new RuntimeException(ex);
			}
		});

		assertEquals(List.of("B", "A", "C"), result.get(1));
	}

	public void testNoStoredInstances() throws Exception {
		Map<String, TLType> types = types((TLModule) run(MODULE));
		TLClass month = (TLClass) types.get("Month");

		assertTrue("A transient type is stored in no table.",
			AttributeOperations.typesByTableName(month).isEmpty());
		try (CloseableIterator<TLObject> instances = AttributeOperations.allInstancesIterator(month, TLObject.class)) {
			assertFalse(instances.hasNext());
		}
		try (CloseableIterator<TLObject> instances = AttributeOperations.allDirectInstances(month, TLObject.class)) {
			assertFalse(instances.hasNext());
		}
		try (CloseableIterator<TLObject> instances =
			AttributeOperations.allDirectInstances(month, true, TLObject.class)) {
			assertFalse(instances.hasNext());
		}
		assertEquals(List.of(),
			AttributeOperations.instancesWithValue(month, "name", "2026-07", TLObject.class));
	}

	public void testAllOfTransientType() throws Exception {
		Object result = run("{"
			+ "module = " + MODULE + ";"
			+ "month = $module.moduleType('Month');"
			+ "$month.new();"
			+ "all($month);"
			+ "}");

		assertEquals("A transient type has no stored instances, also not the transient one just created.",
			List.of(), List.copyOf((Collection<?>) result));
	}

	public void testLabels() throws Exception {
		Map<String, TLType> types = types((TLModule) run(MODULE));
		TLClass month = (TLClass) types.get("Month");
		TLType entry = (TLType) types.get("Entry");

		assertEquals("Monat", label(Locale.GERMAN, month));
		assertEquals("Month", label(Locale.ENGLISH, month));
		assertEquals("Posten", partLabel(Locale.GERMAN, month.getPart("entries")));
		assertEquals("Items", partLabel(Locale.ENGLISH, month.getPart("entries")));

		// Without annotation, a type and an attribute are labeled with their names.
		assertEquals("Entry", label(Locale.GERMAN, entry));
		assertEquals("Name", partLabel(Locale.GERMAN, month.getPart("name")));
	}

	public void testNewModuleOnEachCall() throws Exception {
		TLModule first = (TLModule) run(MODULE);
		TLModule second = (TLModule) run(MODULE);

		assertNotSame("Every call creates a module of its own, also with the same name.", first, second);
		assertNotSame(first.getType("Month"), second.getType("Month"));
	}

	public void testExplicitlyTransient() throws Exception {
		TLObject entry = (TLObject) run("{"
			+ "new(" + MODULE + ".moduleType('Entry'), transient: true);"
			+ "}");

		assertTrue(entry.tTransient());
	}

	public void testNoPersistentObject() throws Exception {
		assertFails(I18NConstants.ERROR_NO_PERSISTENT_OBJECT_OF_TRANSIENT_TYPE__TYPE, "{"
			+ "new(" + MODULE + ".moduleType('Entry'), transient: false);"
			+ "}");
	}

	public void testGeneralizationFromApplication() throws Exception {
		assertFails(I18NConstants.ERROR_TRANSIENT_GENERALIZATION__TYPE_GENERALIZATION,
			"modelInstantiateModule('<module name=\"test.report\"><class name=\"A\">"
				+ "<generalizations><generalization type=\"tl.model:TLClass\"/></generalizations>"
				+ "</class></module>')");
	}

	public void testExistingModule() throws Exception {
		assertFails(I18NConstants.ERROR_MODULE_EXISTS__NAME,
			"modelInstantiateModule('<module name=\"tl.core\"><class name=\"A\"/></module>')");
	}

	public void testTwoModules() throws Exception {
		assertFails(I18NConstants.ERROR_NOT_ONE_MODULE__COUNT,
			"modelInstantiateModule('<module name=\"test.a\"/><module name=\"test.b\"/>')");
	}

	public void testInvalidXml() throws Exception {
		assertFails(I18NConstants.ERROR_INVALID_MODULE_DEFINITION__PROBLEM,
			"modelInstantiateModule('<module name=\"test.report\"><class name=\"A\">')");
	}

	public void testUnknownAttributeType() throws Exception {
		assertFails(I18NConstants.ERROR_INVALID_MODULE_DEFINITION__PROBLEM,
			"modelInstantiateModule('<module name=\"test.report\"><class name=\"A\"><attributes>"
				+ "<property name=\"x\" type=\"test.unknown:Type\"/>"
				+ "</attributes></class></module>')");
	}

	private static Map<String, TLType> types(TLModule module) {
		Map<String, TLType> result = new HashMap<>();
		for (TLType type : module.getTypes()) {
			result.put(type.getName(), type);
		}
		return result;
	}

	private static String label(Locale locale, TLType type) {
		return Resources.getInstance(locale).getString(TLModelNamingConvention.getTypeLabelKey(type));
	}

	private static String partLabel(Locale locale, TLStructuredTypePart part) {
		return Resources.getInstance(locale).getString(TLModelI18N.getI18NKey(part));
	}

	private static void assertFails(ResKeyTemplate expected, String script) throws Exception {
		try {
			run(script);
		} catch (RuntimeException ex) {
			for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
				if (cause instanceof TopLogicException tlEx
					&& expected.getKey().equals(tlEx.getErrorKey().getKey())) {
					return;
				}
			}
			throw new AssertionError("Expected error " + expected + ".", ex);
		}
		fail("Expected error " + expected + ".");
	}

	/**
	 * Not {@link #eval(String, Object...)}: every evaluation creates a new transient module, so an
	 * interpreted and a compiled evaluation never yield equal results.
	 */
	private static Object run(String script, Object... args) throws Exception {
		return execute(search(script), args);
	}

	public static Test suite() {
		return suite(TestTransientModuleFunctions.class);
	}

}
