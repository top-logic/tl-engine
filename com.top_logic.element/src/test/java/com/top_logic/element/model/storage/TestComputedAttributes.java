/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.storage;

import static com.top_logic.element.model.storage.ComputedAttributeChecks.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.util.ElementWebTestSetup;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.accesstoken.AccessToken;
import com.top_logic.element.accesstoken.AccessTokenImpl;
import com.top_logic.element.accesstoken.AccessTokenPermissions;
import com.top_logic.element.accesstoken.AccessTokens;
import com.top_logic.element.changelog.model.ChangeSet;
import com.top_logic.element.changelog.model.I18NConstants;
import com.top_logic.element.changelog.model.trans.TransientChangeSet;
import com.top_logic.element.version.intf.Tag;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.Document;
import com.top_logic.knowledge.wrap.WebFolder;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLObject;
import com.top_logic.tool.boundsec.wrap.Group;

/**
 * Test of the computed attributes in the models of <code>tl-element</code>: each has the value of
 * the Java method it stands for and is empty for an object of another implementation class.
 *
 * <p>
 * The attributes of the module <code>tl.model</code> are compared with the Java API in
 * {@link test.com.top_logic.element.meta.TestTLMetaModel}.
 * </p>
 */
public class TestComputedAttributes extends BasicTestCase {

	private static final String PERMISSION = "test-a";

	private final List<TLObject> _created = new ArrayList<>();

	@Override
	protected void tearDown() throws Exception {
		inTransaction(() -> _created.forEach(TLObject::tDelete));
		_created.clear();
		super.tearDown();
	}

	/** The attributes of an access token as a connection. */
	public void testAccessToken() {
		AccessToken token =
			AccessTokens.create(root(), "computed", null, List.of(PERMISSION), null).token();
		_created.add(token);

		assertComputed("computed", token, AccessToken.CONNECTION_NAME_ATTR);
		assertComputed(root(), token, AccessToken.CONNECTION_OWNER_ATTR);
		assertNotNull(token.getCreatedAt());
		assertComputed(token.getCreatedAt(), token, AccessToken.CONNECTION_CREATED_ATTR);
		assertComputed(((AccessTokenImpl) token).connectionKind(), token, AccessToken.CONNECTION_KIND_ATTR);
		assertComputed(PERMISSION, token, AccessToken.CONNECTION_PERMISSIONS_ATTR);
	}

	/** The attributes of an account and its groups. */
	public void testAccounts() {
		assertNotNull(root().computeLocale());
		assertComputed(root().computeLocale(), root(), Person.LOCALE);

		Group group = create(() -> Group.createGroup("computed"));
		assertComputed(group.isDefaultGroup(), group, "defaultGroup");
	}

	/** The attributes of documents and folders. */
	public void testFolder() {
		Document document = create(() -> Document.createDocument("computed", kb()));
		WebFolder folder = create(() -> WebFolder.createFolder(kb(), "computed"));
		inTransaction(() -> folder.add(document));

		assertComputed(document.getData(), document, Document.CONTENT_ATTR);
		assertEquals(Set.of(document), Set.copyOf(folder.getContent()));
		assertEquals(Set.of(document), toSet((Iterable<?>) folder.tValueByName("content")));
	}

	/** The time of a tag. */
	public void testTag() {
		Tag tag = create(() -> Tag.createTag("computed"));

		assertNotNull(tag.getRevisionDate());
		assertComputed(tag.getRevisionDate(), tag, Tag.DATE_ATTR);
	}

	/** The attributes of a revision. */
	public void testRevision() {
		create(() -> Tag.createTag("revision"));
		Revision revision = HistoryUtils.getLastRevision();

		assertComputed(revision.getCommitNumber(), revision, Revision.REVISION_ATTR);
		assertComputed(revision.resolveDate(), revision, Revision.DATE_ATTR);
		assertComputed(revision.resolveAuthor(), revision, Revision.AUTHOR_ATTR);
		assertComputed(revision.getLog(), revision, Revision.LOG_ATTR);
	}

	/** A change set is recognized as undoing or redoing another one. */
	public void testChangeSet() {
		assertChangeSet(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE, false, false);
		assertChangeSet(I18NConstants.REVERTED__MSG_REV.fill("message", 1L), true, false);
		assertChangeSet(I18NConstants.REDO__MSG_REV.fill("message", 1L), false, true);
	}

	private void assertChangeSet(ResKey message, boolean revert, boolean redo) {
		ChangeSet changeSet = new TransientChangeSet();
		changeSet.setMessage(message);
		assertComputed(revert, changeSet, ChangeSet.IS_REVERT_ATTR);
		assertComputed(redo, changeSet, ChangeSet.IS_REDO_ATTR);
	}

	/** An attribute computed with the Java API is empty for an object without that API. */
	public void testEmptyForOtherImplementation() {
		assertEquals(13, checkEmptyForOtherImplementation("tl.model"));
		assertEquals(4, checkEmptyForOtherImplementation("tl.core"));
		assertEquals(2, checkEmptyForOtherImplementation("tl.folder"));
		assertEquals(7, checkEmptyForOtherImplementation("tl.accounts"));
		assertEquals(2, checkEmptyForOtherImplementation("tl.changelog"));
		assertEquals(1, checkEmptyForOtherImplementation("Tag"));
	}

	private <T extends TLObject> T create(Supplier<T> factory) {
		List<T> result = new ArrayList<>();
		inTransaction(() -> result.add(factory.get()));
		_created.add(result.get(0));
		return result.get(0);
	}

	private static void inTransaction(Runnable modification) {
		ThreadContext.withoutSecurityChecks(() -> {
			try (Transaction tx =
				kb().beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE)) {
				modification.run();
				tx.commit();
			}
		});
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	private static Person root() {
		return PersonManager.getManager().getRoot();
	}

	/**
	 * The suite of tests to perform.
	 */
	public static Test suite() {
		Test suite = ServiceTestSetup.createSetup(new TestSuite(TestComputedAttributes.class),
			TLSecurityDeviceManager.Module.INSTANCE, PersonManager.Module.INSTANCE,
			AccessTokenPermissions.Module.INSTANCE);
		return ElementWebTestSetup.createElementWebTestSetup(suite);
	}

}
