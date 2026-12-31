/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.tools.rewrite;

import java.io.StringReader;

import org.w3c.dom.Document;
import org.xml.sax.InputSource;

import junit.framework.Test;

import test.com.top_logic.ModuleLicenceTestSetup;
import test.com.top_logic.basic.AssertProtocol;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.xml.DOMUtil;
import com.top_logic.knowledge.service.migration.MigrationConfig;
import com.top_logic.knowledge.service.migration.MigrationProcessor;
import com.top_logic.knowledge.service.migration.MigrationUtil;

/**
 * Test of {@link XSLTLayoutRewrite} with the transformations of the migrations of the module
 * {@code tl}.
 */
@SuppressWarnings("javadoc")
public class TestXSLTLayoutRewrite extends BasicTestCase {

	private static final String LAYOUT_KEY = "test/folder.layout.xml";

	private static final String FOLDER_TEMPLATE = "commons/webfolder/documents.template.xml";

	private static final String FOREIGN_TEMPLATE = "test/foreign.template.xml";

	private static final String CONFIG_NS = "xmlns:config=\"http://www.top-logic.com/ns/config/6.0\"";

	/** The arguments of a stored folder lose the option, everything else stays. */
	public void testRemoveAnalyzeDocuments() throws Exception {
		assertRewrite(FOLDER_TEMPLATE,
			"<arguments hasClipboardCommand=\"true\"><name><en>Files</en></name></arguments>",
			"<arguments analyzeDocuments=\"true\" hasClipboardCommand=\"true\"><name><en>Files</en></name></arguments>");
	}

	/** The option is removed from a folder nested in the arguments of another template. */
	public void testRemoveAnalyzeDocumentsNested() throws Exception {
		assertRewrite(FOREIGN_TEMPLATE,
			"<arguments " + CONFIG_NS + "><components><config:template-call template=\"" + FOLDER_TEMPLATE
				+ "\"><arguments updateDocuments=\"false\"/></config:template-call></components></arguments>",
			"<arguments " + CONFIG_NS + "><components><config:template-call template=\"" + FOLDER_TEMPLATE
				+ "\"><arguments analyzeDocuments=\"false\" updateDocuments=\"false\"/></config:template-call></components></arguments>");
	}

	/** The option is removed from a folder component configured without a template. */
	public void testRemoveAnalyzeDocumentsOfComponent() throws Exception {
		assertRewrite(FOREIGN_TEMPLATE,
			"<arguments><dialogs><component class=\"com.top_logic.common.webfolder.ui.WebFolderComponent\" name=\"a\"/></dialogs></arguments>",
			"<arguments><dialogs><component analyzeDocuments=\"true\" class=\"com.top_logic.common.webfolder.ui.WebFolderComponent\" name=\"a\"/></dialogs></arguments>");
	}

	/** A folder without the option is not touched. */
	public void testFolderWithoutAnalyzeDocuments() throws Exception {
		assertUnchanged(FOLDER_TEMPLATE, "<arguments hasClipboardCommand=\"true\"/>");
	}

	/** Line breaks and special characters in the arguments of any layout survive. */
	public void testSpecialCharacters() throws Exception {
		assertUnchanged(FOREIGN_TEMPLATE, "<arguments expr=\"x -&gt; $x&#10;&#9;.get(&quot;a&quot;)\">\n"
			+ "\t<function><![CDATA[x -> $x < 1 && true\n]]></function><!-- \u00e4 -->\n</arguments>");
	}

	/** An argument of the same name of another template stays, also in a nested call. */
	public void testForeignAnalyzeDocuments() throws Exception {
		assertUnchanged(FOREIGN_TEMPLATE, "<arguments analyzeDocuments=\"true\"/>");
		assertUnchanged(FOLDER_TEMPLATE,
			"<arguments " + CONFIG_NS + "><dialogs><config:template-call template=\"" + FOREIGN_TEMPLATE
				+ "\"><arguments analyzeDocuments=\"true\"/></config:template-call></dialogs></arguments>");
	}

	/** A rewrite with configured templates only processes the layouts of these templates. */
	public void testConfiguredTemplates() throws Exception {
		XSLTLayoutRewrite rewrite = rewrite("Ticket_26365_Replace_offerClear_in_selector_template");
		String arguments = "<arguments offerClear=\"false\"/>";

		Document selector = parse(arguments);
		assertTrue(rewrite.rewriteLayout(LAYOUT_KEY, "com.top_logic/selector.template.xml", selector));
		assertEquals("true", selector.getDocumentElement().getAttribute("defaultSelection"));

		Document foreign = parse(arguments);
		assertFalse(rewrite.rewriteLayout(LAYOUT_KEY, FOREIGN_TEMPLATE, foreign));
		assertEquals("false", foreign.getDocumentElement().getAttribute("offerClear"));
	}

	private void assertRewrite(String template, String expected, String arguments) throws Exception {
		Document document = parse(arguments);
		assertTrue(analyzeDocumentsRewrite().rewriteLayout(LAYOUT_KEY, template, document));
		assertEquals(DOMUtil.toString(parse(expected)), DOMUtil.toString(document));
	}

	private void assertUnchanged(String template, String arguments) throws Exception {
		Document document = parse(arguments);
		assertFalse(analyzeDocumentsRewrite().rewriteLayout(LAYOUT_KEY, template, document));
		assertEquals(DOMUtil.toString(parse(arguments)), DOMUtil.toString(document));
	}

	/** Parses the arguments in the same way as {@link LayoutMigrationProcessor}. */
	private static Document parse(String xml) throws Exception {
		return DOMUtil.getDocumentBuilder().parse(new InputSource(new StringReader(xml)));
	}

	private XSLTLayoutRewrite analyzeDocumentsRewrite() {
		return rewrite("Ticket_31083_remove_analyze_documents");
	}

	/** The rewrite configured in the given migration. */
	private XSLTLayoutRewrite rewrite(String migrationName) {
		MigrationConfig migration = MigrationUtil.readMigrationConfig(new AssertProtocol(),
			MigrationUtil.newVersion("tl", migrationName));
		PolymorphicConfiguration<? extends MigrationProcessor> processor = migration.getProcessors().get(0);
		XSLTLayoutRewrite result = (XSLTLayoutRewrite) SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY
			.getInstance(((RewriteMigrationProcessor.Config<?>) processor).getRewriter());
		result.init(new AssertProtocol());
		return result;
	}

	/**
	 * Test suite.
	 */
	public static Test suite() {
		return ModuleLicenceTestSetup
			.setupModule(ServiceTestSetup.createSetup(TestXSLTLayoutRewrite.class, TypeIndex.Module.INSTANCE));
	}

}
