/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.kbbased.storage;

import java.util.Collection;
import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.element.util.ElementWebTestSetup;
import test.com.top_logic.knowledge.wrap.AbstractDocumentTest;

import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.Document;
import com.top_logic.knowledge.wrap.WebFolder;
import com.top_logic.model.TLObject;
import com.top_logic.tool.boundsec.BoundObject;

/**
 * Test of the {@link LinkStorage.LinkStorageConfig#getFilter() filter} of a {@link LinkStorage}.
 *
 * <p>
 * The reference {@code tl.folder:WebFolder#ownedContent} stores its values in the links of the
 * table {@code hasFolderContent} without link type, i.e. the links marking an ownership. Links
 * of other contents, e.g. soft links, are written by {@link WebFolder} as well, but store no value
 * of the reference.
 * </p>
 */
@SuppressWarnings("javadoc")
public class TestLinkStorageFilter extends BasicTestCase {

	private static final String OWNED_CONTENT = "ownedContent";

	private static final String FOLDER = "folder";

	private WebFolder _folder;

	private WebFolder _otherFolder;

	private Document _document;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		inTransaction(() -> {
			_folder = WebFolder.createRootFolderNoDSN(kb(), "TestLinkStorageFilter");
			_otherFolder = WebFolder.createRootFolderNoDSN(kb(), "TestLinkStorageFilterOther");
			_document = createDocument("document.txt");
		});
	}

	@Override
	protected void tearDown() throws Exception {
		inTransaction(() -> {
			for (TLObject object : List.of(_document, _folder, _otherFolder)) {
				if (object.tValid()) {
					// Removing an owned document from its folder deletes it.
					object.tDelete();
				}
			}
		});
		_document = null;
		_folder = null;
		_otherFolder = null;
		super.tearDown();
	}

	public void testFilterSelectsOwnershipLinks() {
		inTransaction(() -> {
			_folder.tAdd(_folder.tType().getPart(OWNED_CONTENT), _document);
			_otherFolder.add(_document);
		});

		assertEquals("A link written by the storage marks an ownership.", Set.of(_document),
			Set.copyOf(_folder.getOwnedContent()));
		assertEquals(Set.of(_document), Set.copyOf(ownedContent(_folder)));
		assertEquals("A soft link stores no value of the reference.", Set.of(), Set.copyOf(ownedContent(_otherFolder)));
		assertTrue("The soft link is content of the folder.", _otherFolder.getContent().contains(_document));

		assertEquals("The inverse reference only follows the ownership.", _folder, _document.tValueByName(FOLDER));
	}

	public void testFilterAppliesToLinksOfOwnCode() {
		inTransaction(() -> kb().createAssociation(_folder.tHandle(), _document.tHandle(),
			WebFolder.CONTENTS_ASSOCIATION));
		assertEquals("A link without link type marks an ownership.", Set.of(_document),
			Set.copyOf(ownedContent(_folder)));
		assertEquals(_folder, _document.tValueByName(FOLDER));

		inTransaction(() -> _folder.remove(_document));
		assertEquals(Set.of(), Set.copyOf(ownedContent(_folder)));
	}

	public void testOwningFolderIsSecurityParent() {
		inTransaction(() -> {
			_folder.tAdd(_folder.tType().getPart(OWNED_CONTENT), _document);
			_otherFolder.add(_document);
		});

		Collection<? extends BoundObject> parents = _document.getSecurityParents();
		assertTrue("The owning folder passes on its roles: " + parents, parents.contains(_folder));
		assertFalse("A folder linking the document does not: " + parents, parents.contains(_otherFolder));
	}

	public void testMovedDocumentChangesInverseReference() {
		inTransaction(() -> _folder.tAdd(_folder.tType().getPart(OWNED_CONTENT), _document));
		assertEquals(_folder, _document.tValueByName(FOLDER));

		inTransaction(() -> {
			_folder.tRemove(_folder.tType().getPart(OWNED_CONTENT), _document);
			_otherFolder.tAdd(_otherFolder.tType().getPart(OWNED_CONTENT), _document);
		});
		assertEquals(_otherFolder, _document.tValueByName(FOLDER));
		assertEquals(Set.of(), Set.copyOf(_folder.getContent()));
	}

	@SuppressWarnings("unchecked")
	private static Collection<? extends TLObject> ownedContent(WebFolder folder) {
		return (Collection<? extends TLObject>) folder.tValueByName(OWNED_CONTENT);
	}

	private Document createDocument(String name) {
		try {
			return (Document) AbstractDocumentTest.createDocumentKO(kb(), name).getWrapper();
		} catch (Exception ex) {
			throw new RuntimeException(ex);
		}
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	private static void inTransaction(Runnable modification) {
		ThreadContext.withoutSecurityChecks(() -> {
			try (Transaction tx = kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
				modification.run();
				tx.commit();
			}
		});
	}

	/** Return the suite of tests to perform. */
	public static Test suite() {
		return ElementWebTestSetup.createElementWebTestSetup(new TestSuite(TestLinkStorageFilter.class));
	}

}
