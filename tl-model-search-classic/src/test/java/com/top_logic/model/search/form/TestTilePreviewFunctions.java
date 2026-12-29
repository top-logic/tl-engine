/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.form;

import java.io.IOException;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.Flavor;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.provider.MetaResourceProvider;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.script.AbstractConfiguredFunctionTest;
import com.top_logic.util.error.TopLogicException;

/**
 * Test of the functions configured in {@link DisplayDocumentBuilder}, {@link DocumentTilePreview}
 * and {@link ExprBasedTilePreview}: reading scripts in the forms used by persisted layouts, writing
 * them back, and Java implementations.
 */
@SuppressWarnings("javadoc")
public class TestTilePreviewFunctions extends AbstractConfiguredFunctionTest {

	private static final String BUILDER_TAG = "modelBuilder";

	private static final String DOCUMENT_PREVIEW_TAG = "preview";

	private static final String EXPR_PREVIEW_TAG = "expr-preview";

	private static final String MODEL = "selection(TileTable)";

	private static final String NAME_ATTRIBUTE = "`tl.accounts:Person#name`";

	/**
	 * A script returning a list containing the document, as in persisted layouts.
	 */
	private static final String DOCUMENT_SCRIPT =
		"model -> list(binary(name: $model.get(" + NAME_ATTRIBUTE + ") + '.txt', data: 'content'))";

	private static final String LABEL_SCRIPT = "model -> 'Tile ' + $model.get(" + NAME_ATTRIBUTE + ")";

	private static final String DESCRIPTION_SCRIPT = "model -> #('Description'@en, 'Beschreibung'@de)";

	private static final String IMAGE_SCRIPT = "model -> 'css:fas fa-bug'";

	private static final String UNKNOWN_CLASS = "com.top_logic.model.search.form.NoSuchDocumentProvider";

	/**
	 * {@link DisplayDocumentBuilder.Config.DocumentProvider} configured by its class name.
	 */
	public static class FixedDocument implements DisplayDocumentBuilder.Config.DocumentProvider {
		@Override
		public BinaryDataSource getDocument(TLObject model) {
			return BinaryDataFactory.createBinaryData("fixed".getBytes(), "text/plain", "fixed.txt");
		}
	}

	public void testDocumentScript() throws ConfigurationException, IOException {
		Person root = root();
		DisplayDocumentBuilder.Config builder = readBuilder(attribute(DisplayDocumentBuilder.Config.DOCUMENT, DOCUMENT_SCRIPT));
		BinaryDataSource document = instance(builder.getDocument()).getDocument(root);
		assertEquals(root.getName() + ".txt", document.getName());
		assertEquals("content", content(document));

		DocumentTilePreview.Config preview =
			readDocumentPreview(attribute(DocumentTilePreview.Config.DOCUMENT, DOCUMENT_SCRIPT));
		assertEquals(root.getName() + ".txt", instance(preview.getDocument()).getDocument(root).getName());
	}

	/**
	 * Script forms found in persisted layouts: a script without parameter, an empty result, and a
	 * script as element content.
	 */
	public void testPersistedDocumentScriptForms() throws ConfigurationException {
		Person root = root();
		DisplayDocumentBuilder.Config constant = readBuilder(
			attribute(DisplayDocumentBuilder.Config.DOCUMENT, "binary(name: 'constant.txt', data: 'constant')"));
		assertEquals("constant.txt", instance(constant.getDocument()).getDocument(root).getName());

		DisplayDocumentBuilder.Config empty = readBuilder(attribute(DisplayDocumentBuilder.Config.DOCUMENT, "model -> list()"));
		assertNull(instance(empty.getDocument()).getDocument(root));

		DocumentTilePreview.Config element = read(DOCUMENT_PREVIEW_TAG, DocumentTilePreview.Config.class,
			"<" + DOCUMENT_PREVIEW_TAG + "><" + DocumentTilePreview.Config.DOCUMENT + ">"
				+ "model -> binary(name: 'element.txt', data: 'x')"
				+ "</" + DocumentTilePreview.Config.DOCUMENT + "></" + DOCUMENT_PREVIEW_TAG + ">");
		assertEquals("element.txt", instance(element.getDocument()).getDocument(root).getName());
	}

	public void testNoDocument() throws ConfigurationException {
		DisplayDocumentBuilder.Config config = readBuilder(attribute(DisplayDocumentBuilder.Config.DOCUMENT, "model -> 42"));
		try {
			instance(config.getDocument()).getDocument(root());
			fail("A number is no document.");
		} catch (TopLogicException ex) {
			assertNotNull(ex.getErrorKey());
		}
	}

	public void testInstantiateBuilder() throws ConfigurationException {
		DisplayDocumentBuilder.Config config =
			readBuilder(attribute(DisplayDocumentBuilder.Config.DOCUMENT, DOCUMENT_SCRIPT));
		DisplayDocumentBuilder builder = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config);
		assertTrue(builder.supportsModel(root(), null));
		assertFalse(builder.supportsModel("no object", null));
	}

	public void testPreviewScripts() throws ConfigurationException {
		Person root = root();
		ExprBasedTilePreview.Config config = readExprPreview(
			attribute(ExprBasedTilePreview.Config.LABEL, LABEL_SCRIPT)
				+ attribute(ExprBasedTilePreview.Config.DESCRIPTION, DESCRIPTION_SCRIPT)
				+ attribute(ExprBasedTilePreview.Config.IMAGE, IMAGE_SCRIPT));
		assertEquals("Tile " + root.getName(), instance(config.getLabel()).getText(root));
		String description = instance(config.getDescription()).getText(root);
		assertTrue(description, List.of("Description", "Beschreibung").contains(description));
		ThemeImage image = instance(config.getImage()).getImage(root);
		assertEquals("css:fas fa-bug", image.toEncodedForm());

		ExprBasedTilePreview.Config noImage = readExprPreview(
			attribute(ExprBasedTilePreview.Config.LABEL, "'Constant'")
				+ attribute(ExprBasedTilePreview.Config.IMAGE, "model -> null"));
		assertEquals("Constant", instance(noImage.getLabel()).getText(root));
		assertNull(noImage.getDescription());
		assertNull(instance(noImage.getImage()).getImage(root));

		ExprBasedTilePreview.Config objectImage = readExprPreview(
			attribute(ExprBasedTilePreview.Config.LABEL, "'Object'")
				+ attribute(ExprBasedTilePreview.Config.IMAGE, "model -> $model"));
		assertEquals("An object stands for its icon.", MetaResourceProvider.INSTANCE.getImage(root, Flavor.DEFAULT),
			instance(objectImage.getImage()).getImage(root));
	}

	public void testRoundTrip() throws Exception {
		DisplayDocumentBuilder.Config builder =
			readBuilder(attribute(DisplayDocumentBuilder.Config.DOCUMENT, DOCUMENT_SCRIPT));
		String builderXML = toXML(BUILDER_TAG, DisplayDocumentBuilder.Config.class, builder);
		assertAttribute(builderXML, DisplayDocumentBuilder.Config.DOCUMENT, DOCUMENT_SCRIPT);
		assertEquals(builder, read(BUILDER_TAG, DisplayDocumentBuilder.Config.class, builderXML));

		DocumentTilePreview.Config documentPreview =
			readDocumentPreview(attribute(DocumentTilePreview.Config.DOCUMENT, DOCUMENT_SCRIPT));
		String documentPreviewXML = toXML(DOCUMENT_PREVIEW_TAG, DocumentTilePreview.Config.class, documentPreview);
		assertAttribute(documentPreviewXML, DocumentTilePreview.Config.DOCUMENT, DOCUMENT_SCRIPT);
		assertEquals(documentPreview, read(DOCUMENT_PREVIEW_TAG, DocumentTilePreview.Config.class, documentPreviewXML));

		ExprBasedTilePreview.Config preview = readExprPreview(
			attribute(ExprBasedTilePreview.Config.LABEL, LABEL_SCRIPT)
				+ attribute(ExprBasedTilePreview.Config.DESCRIPTION, DESCRIPTION_SCRIPT)
				+ attribute(ExprBasedTilePreview.Config.IMAGE, IMAGE_SCRIPT));
		String previewXML = toXML(EXPR_PREVIEW_TAG, ExprBasedTilePreview.Config.class, preview);
		assertAttribute(previewXML, ExprBasedTilePreview.Config.LABEL, LABEL_SCRIPT);
		assertAttribute(previewXML, ExprBasedTilePreview.Config.DESCRIPTION, DESCRIPTION_SCRIPT);
		assertAttribute(previewXML, ExprBasedTilePreview.Config.IMAGE, IMAGE_SCRIPT);
		assertEquals(preview, read(EXPR_PREVIEW_TAG, ExprBasedTilePreview.Config.class, previewXML));
	}

	public void testJavaImplementation() throws Exception {
		DisplayDocumentBuilder.Config config =
			readBuilder(attribute(DisplayDocumentBuilder.Config.DOCUMENT, FixedDocument.class.getName()));
		DisplayDocumentBuilder.Config.DocumentProvider document = instance(config.getDocument());
		assertTrue(document instanceof FixedDocument);
		assertEquals("fixed.txt", document.getDocument(root()).getName());

		DisplayDocumentBuilder.Config copy =
			read(BUILDER_TAG, DisplayDocumentBuilder.Config.class,
				toXML(BUILDER_TAG, DisplayDocumentBuilder.Config.class, config));
		assertTrue(instance(copy.getDocument()) instanceof FixedDocument);
	}

	public void testUnknownClass() {
		try {
			readBuilder(attribute(DisplayDocumentBuilder.Config.DOCUMENT, UNKNOWN_CLASS));
			fail("An unknown implementation class must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(UNKNOWN_CLASS));
		}
	}

	public void testNonImplementingClass() {
		String className = FixedDocument.class.getName();
		try {
			readExprPreview(attribute(ExprBasedTilePreview.Config.LABEL, className));
			fail("A class not implementing the function interface must not be accepted.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(className));
		}
	}

	public void testInvalidScript() {
		try {
			readBuilder(attribute(DisplayDocumentBuilder.Config.DOCUMENT, "model -> -> 1"));
			fail("Syntax error expected.");
		} catch (ConfigurationException | ConfigurationError ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("Syntax error"));
		}
	}

	private static String content(BinaryDataSource document) throws IOException {
		return StreamUtilities.readAllFromStream(document, "utf-8");
	}

	private static DisplayDocumentBuilder.Config readBuilder(String attributes) throws ConfigurationException {
		return read(BUILDER_TAG, DisplayDocumentBuilder.Config.class,
			"<" + BUILDER_TAG + attributes + "/>");
	}

	private static DocumentTilePreview.Config readDocumentPreview(String attributes) throws ConfigurationException {
		return read(DOCUMENT_PREVIEW_TAG, DocumentTilePreview.Config.class,
			"<" + DOCUMENT_PREVIEW_TAG + attributes + "/>");
	}

	private static ExprBasedTilePreview.Config readExprPreview(String attributes) throws ConfigurationException {
		return read(EXPR_PREVIEW_TAG, ExprBasedTilePreview.Config.class,
			"<" + EXPR_PREVIEW_TAG + attributes + attribute(ExprBasedTilePreview.Config.MODEL, MODEL) + "/>");
	}

	/**
	 * The {@link Test} suite of this test case.
	 *
	 * <p>
	 * The functions do not depend on the database, so the default one is enough; the inherited
	 * suite would repeat the test for every configured database.
	 * </p>
	 */
	public static Test suite() {
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(TestTilePreviewFunctions.class, getModules()));
	}

}
