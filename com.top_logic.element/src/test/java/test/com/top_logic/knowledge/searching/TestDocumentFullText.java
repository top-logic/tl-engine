/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.searching;

import java.nio.charset.StandardCharsets;

import junit.framework.Test;

import test.com.top_logic.basic.DefaultTestFactory;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.knowledge.wrap.AbstractDocumentTest;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.convert.FormatConverterFactory;
import com.top_logic.dsa.util.MimeTypes;
import com.top_logic.knowledge.searching.BinaryContentFullText;
import com.top_logic.knowledge.searching.FullTexts;
import com.top_logic.knowledge.service.I18NConstants;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.Document;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.util.model.ModelService;

/**
 * Test for the full text of a {@link Document}, which contains the text of its content through the
 * derived attribute {@link Document#CONTENT_ATTR}.
 */
@SuppressWarnings("javadoc")
public class TestDocumentFullText extends AbstractDocumentTest {

	private static final String DOCUMENT_NAME = "fullTextDocument.txt";

	private static final String CONTENT_WORD = "Quetzalcoatlus";

	/**
	 * The derived attribute {@link Document#CONTENT_ATTR} delivers the content of the document and
	 * uses the {@link BinaryContentFullText}.
	 */
	public void testContentAttribute() throws Exception {
		Document document = createDocumentWithContent();

		TLStructuredTypePart content = document.tType().getPart(Document.CONTENT_ATTR);
		assertNotNull(content);
		assertTrue(content.isDerived());
		assertTrue(FullTexts.isFullTextRelevant(content));
		assertSame(BinaryContentFullText.class, FullTexts.getExtractor(content).getClass());

		BinaryData value = (BinaryData) document.tValue(content);
		assertNotNull(value);
		assertEquals(DOCUMENT_NAME, value.getName());
		assertEquals("text/plain", value.getContentType());
	}

	/**
	 * The full text of a document contains its name and the text of its content.
	 */
	public void testFullText() throws Exception {
		Document document = createDocumentWithContent();

		String fullText = FullTexts.getFullText(document);
		assertTrue("Content missing in full text: " + fullText, fullText.contains(CONTENT_WORD));
		assertTrue("Name missing in full text: " + fullText, fullText.contains(DOCUMENT_NAME));
	}

	private Document createDocumentWithContent() {
		Document document = getOrCreateChildDocument(DOCUMENT_NAME);
		byte[] text = ("The " + CONTENT_WORD + " was a large flying reptile.").getBytes(StandardCharsets.UTF_8);
		KnowledgeBase kb = document.getKnowledgeBase();
		try (Transaction tx = kb.beginTransaction(I18NConstants.NO_COMMIT_MESSAGE)) {
			assertTrue(document.update(BinaryDataFactory.createBinaryData(text, "text/plain", DOCUMENT_NAME)));
			tx.commit();
		}
		return document;
	}

	public static Test suite() {
		return KBSetup.getKBTest(TestDocumentFullText.class, KBSetup.DEFAULT_KB,
			ServiceTestSetup.createStarterFactoryForModules(DefaultTestFactory.INSTANCE,
				PersistencyLayer.Module.INSTANCE,
				MimeTypes.Module.INSTANCE,
				ModelService.Module.INSTANCE,
				FormatConverterFactory.Module.INSTANCE));
	}

}
