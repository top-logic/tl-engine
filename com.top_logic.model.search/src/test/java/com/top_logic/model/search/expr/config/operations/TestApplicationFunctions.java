/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import java.io.File;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;

import jakarta.servlet.ServletContext;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.core.workspace.ModuleLayoutConstants;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.services.ServletContextService;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.model.TLAssociationEnd;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.search.expr.AssociationNavigation;
import com.top_logic.model.search.expr.Lambda;
import com.top_logic.model.search.expr.SideEffect;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;

/**
 * Test of the TL-Script functions that access the application and its environment.
 */
@SuppressWarnings("javadoc")
public class TestApplicationFunctions extends AbstractSearchExpressionTest {

	private static final String MODULE = "TestTLScriptSecurity";

	private static final String STORE = "k -> v -> storeInSession($v, $k)";

	private static final String LOAD = "k -> loadFromSession($k)";

	public void testSession() throws Exception {
		// Each evaluation of eval() stores the value twice.
		execute(search(STORE), "TestApplicationFunctions", 42.0);
		assertEquals(42.0, eval(LOAD, "TestApplicationFunctions"));
		assertEquals("The previous value.", 42.0, execute(search(STORE), "TestApplicationFunctions", null));
		assertNull(eval(LOAD, "TestApplicationFunctions"));
		assertNull(eval(LOAD, "TestApplicationFunctions-unknown"));
		assertNull(eval(LOAD, (Object) null));
	}

	public void testSessionDropsDeletedObject() throws Exception {
		TLObject object = newObject(MODULE + ":UnsecuredData");
		execute(search(STORE), "TestApplicationFunctions-object", List.of(object));
		assertEquals(List.of(object), eval(LOAD, "TestApplicationFunctions-object"));
		delete(object);
		assertNull(eval(LOAD, "TestApplicationFunctions-object"));
	}

	public void testDatabaseSchema() throws Exception {
		assertTrue(execute(search("dbConfig()")) instanceof SchemaConfiguration);
	}

	public void testContextPath() throws Exception {
		ServletContext context = (ServletContext) Proxy.newProxyInstance(getClass().getClassLoader(),
			new Class<?>[] { ServletContext.class },
			(proxy, method, args) -> switch (method.getName()) {
				case "getContextPath" -> "/test-context";
				case "getRealPath" -> new File(ModuleLayoutConstants.WEBAPP_DIR).getAbsolutePath();
				default -> null;
			});
		ServletContextService.startUpServletContextService(context);
		try {
			assertEquals("/test-context", eval("contextPath()"));
		} finally {
			ModuleUtil.INSTANCE.shutDown(ServletContextService.Module.INSTANCE);
		}
	}

	public void testThemeVariable() throws Exception {
		assertNull(eval("themeVar(null)"));
		assertNull(eval("themeVar('NoSuchVariable')"));
	}

	public void testEnum() throws Exception {
		String type = SideEffect.class.getName();
		assertSame(SideEffect.DATABASE, eval("t -> resolveEnum($t, 'DATABASE')", type));
		assertEquals("DATABASE", eval("e -> enumName($e)", SideEffect.DATABASE));
		assertNull(eval("enumName(null)"));
		assertFails("e -> enumName($e)", "DATABASE");
		try {
			eval("t -> resolveEnum($t, 'DATABASE')", "NoSuchClass");
			fail("No such class.");
		} catch (ConfigurationError | TopLogicException ex) {
			// Expected.
		}
	}

	public void testEncodeXML() throws Exception {
		assertEquals("a &lt; b &amp; c", eval("encodeXML('a < b & c')"));
		assertEquals("", eval("encodeXML(null)"));
		assertEquals("2", eval("encodeXML(2)"));
	}

	public void testConfiguration() throws Exception {
		Map<String, Object> values = Map.of("name", "n1", "$ignored", "x");
		String type = Expr.Arg.class.getName();
		Expr.Arg item =
			(Expr.Arg) execute(search("j -> t -> toConfig($j, intf: $t)"), values, type);
		assertEquals("n1", item.getName());

		List<?> items = (List<?>) execute(search("j -> t -> toConfig($j, intf: $t)"), List.of(values, values), type);
		assertEquals(2, items.size());

		assertFails("j -> toConfig($j)", values);
		assertFails("j -> toConfig($j, 'NoSuchClass')", values);
	}

	public void testRevision() throws Exception {
		assertNull(eval("revision(null)"));
		TLObject object = newObject(MODULE + ":UnsecuredData");
		try {
			assertEquals(HistoryUtils.getRevision(object.tHistoryContext()), eval("x -> revision($x)", object));
		} finally {
			// Other tests count the objects of the type.
			delete(object);
		}
		assertFails("x -> revision($x)", "text");
	}

	public void testIcon() throws Exception {
		assertSame(ThemeImage.none(), eval("icon(null)"));
		assertEquals(ThemeImage.icon("css:fas fa-cog"), eval("icon('css:fas fa-cog')"));
		assertNull(eval("icon([])"));
	}

	public void testPdfToText() throws Exception {
		assertNull(eval("pdf2txt(null)"));
		assertFails("x -> pdf2txt($x)", "text");
	}

	public void testAssociationNavigation() throws Exception {
		TLReference reference = (TLReference) TLModelUtil.findPart(MODULE + ":Employee#account");
		TLAssociationEnd destination = reference.getEnd();
		TLAssociationEnd source = TLModelUtil.getOtherEnd(destination);

		Lambda function = (Lambda) search("x -> associationNavigation($x, `" + TLModelUtil.qualifiedName(source)
			+ "`, `" + TLModelUtil.qualifiedName(destination) + "`)");
		AssociationNavigation navigation = (AssociationNavigation) function.getBody();
		assertEquals(source, navigation.getSourceEnd());
		assertEquals(destination, navigation.getDestinationEnd());

		try {
			search("x -> associationNavigation($x, $x, $x)");
			fail("The association ends must be literals.");
		} catch (ConfigurationError ex) {
			// Expected.
		}
	}

	private static TLObject newObject(String type) {
		try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
			TLObject result = create(type);
			tx.commit();
			return result;
		}
	}

	private static TLObject create(String type) {
		return DynamicModelService.getFactoryFor(MODULE).createObject((TLClass) TLModelUtil.findType(type));
	}

	private void assertFails(String script, Object argument) throws Exception {
		try {
			Object result = execute(search(script), argument);
			fail("Must fail for '" + argument + "', got: " + result);
		} catch (TopLogicException ex) {
			// Expected.
		}
	}

	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestApplicationFunctions.class, getModules(ThemeFactory.Module.INSTANCE)));
	}

}
