/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.rules;

import java.util.HashMap;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.TestUtils;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;
import test.com.top_logic.model.search.model.testScriptPathElement.Assignment;
import test.com.top_logic.model.search.model.testScriptPathElement.Plant;
import test.com.top_logic.model.search.model.testScriptPathElement.TestScriptPathElementFactory;
import test.com.top_logic.model.search.model.testScriptPathElement.ZArea;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.basic.InteractionContext;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.element.boundsec.manager.PersonRoleCache;
import com.top_logic.element.boundsec.manager.StorageAccessManager;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.UpdateEvent;
import com.top_logic.knowledge.service.UpdateListener;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.tool.boundsec.BoundObject;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.TLContextManager;

/**
 * Test of the {@link StorageAccessManager} using the {@link PersonRoleCache}.
 *
 * <p>
 * The option {@link StorageAccessManager.Config#getUsePersonRoleCache()} is switched on in
 * <code>TestPersonRoleCache.config.xml</code>. The model and the rules are the ones of
 * {@link TestScriptPathElement}: The rule <code>Assignment_Reader</code> grants the reader role on an
 * {@link Assignment} to its {@link Assignment#getReaders() readers}.
 * </p>
 */
public class TestPersonRoleCache extends BasicTestCase {

	private KnowledgeBase _kb;

	private final Map<ObjectKey, KnowledgeItem> _toDelete = new HashMap<>();

	private final UpdateListener _creationListener = new UpdateListener() {
		@Override
		public void notifyUpdate(KnowledgeBase sender, UpdateEvent event) {
			_toDelete.putAll(event.getCreatedObjects());
			_toDelete.keySet().removeAll(event.getDeletedObjectKeys());
		}
	};

	private Person _person;

	private Person _other;

	private Assignment _assignment;

	private BoundedRole _reader;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		assertTrue("Person role cache is not switched on.",
			((StorageAccessManager.Config) ((StorageAccessManager) AccessManager.getInstance()).getConfig())
				.getUsePersonRoleCache());

		_kb = PersistencyLayer.getKnowledgeBase();
		_kb.addUpdateListener(_creationListener);
		_reader = BoundedRole.getRoleByName("TestScriptPathElement.Reader");
		_person = TestPerson.createPerson("cachedPerson");
		_other = TestPerson.createPerson("otherPerson");
		try (Transaction tx = beginTX()) {
			TestScriptPathElementFactory factory = TestScriptPathElementFactory.getInstance();
			Plant plant = factory.createPlant();
			plant.setName("plant");
			ZArea area = factory.createZArea();
			area.setName("area");
			_assignment = factory.createAssignment();
			_assignment.setName("assignment");
			_assignment.setPlant(plant);
			_assignment.setArea(area);
			tx.commit();
		}
	}

	@Override
	protected void tearDown() throws Exception {
		_kb.removeUpdateListener(_creationListener);
		try (Transaction tx = beginTX()) {
			KBUtils.deleteAllKI(_toDelete.values().iterator());
			tx.commit();
		}
		_toDelete.clear();
		_kb = null;
		super.tearDown();
	}

	/**
	 * After a commit granting or revoking a role, the same interaction sees the changed role.
	 */
	public void testRoleChangedInInteraction() {
		asPerson(() -> {
			InteractionContext interaction = ThreadContextManager.getInteraction();
			assertReader(false, _person);

			grant(_person);
			assertReader(true, _person);

			revoke(_person);
			assertReader(false, _person);
			assertSame("All checks must happen in one interaction.", interaction,
				ThreadContextManager.getInteraction());
		});
	}

	/**
	 * A check while the thread has uncommitted changes has no influence on the checks after the commit or
	 * rollback.
	 */
	public void testCheckWithUncommittedChanges() {
		asPerson(() -> {
			// Without a check before the transaction.
			try (Transaction tx = beginTX()) {
				_assignment.addReader(_person);
				assertReader(false, _person);
				tx.rollback();
			}
			assertReader(false, _person);

			try (Transaction tx = beginTX()) {
				_assignment.addReader(_person);
				assertReader(false, _person);
				tx.commit();
			}
			assertReader(true, _person);

			try (Transaction tx = beginTX()) {
				_assignment.removeReader(_person);
				assertReader(true, _person);
				tx.rollback();
			}
			assertReader(true, _person);

			try (Transaction tx = beginTX()) {
				_assignment.removeReader(_person);
				assertReader(true, _person);
				tx.commit();
			}
			assertReader(false, _person);
		});
	}

	/**
	 * After switching the current person in an interaction, the roles of the person switched to are
	 * delivered.
	 */
	public void testSwitchPersonInInteraction() {
		grant(_person);
		asPerson(() -> {
			assertReader(true, _person);

			TLContextManager.getSubSession().setPerson(_other);
			assertReader(false, _other);
			assertReader(true, _person);

			TLContextManager.getSubSession().setPerson(_person);
			assertReader(true, _person);
			assertReader(false, _other);

			// Both persons were asked for before the commit that exchanges them.
			try (Transaction tx = beginTX()) {
				_assignment.removeReader(_person);
				_assignment.addReader(_other);
				tx.commit();
			}
			assertReader(false, _person);
			TLContextManager.getSubSession().setPerson(_other);
			assertReader(true, _other);
		});
	}

	private void asPerson(Runnable test) {
		TLContextManager.inPersonContext(_person, test::run);
	}

	private void grant(Person person) {
		try (Transaction tx = beginTX()) {
			_assignment.addReader(person);
			tx.commit();
		}
	}

	private void revoke(Person person) {
		try (Transaction tx = beginTX()) {
			_assignment.removeReader(person);
			tx.commit();
		}
	}

	private void assertReader(boolean expected, Person person) {
		AccessManager accessManager = AccessManager.getInstance();
		BoundObject object = (BoundObject) _assignment;
		assertEquals(expected, accessManager.getRoles(person, object).contains(_reader));
		assertEquals(expected, accessManager.hasRole(person, object, list(_reader)));
	}

	private Transaction beginTX() {
		return _kb.beginTransaction(com.top_logic.knowledge.service.I18NConstants.NO_COMMIT_MESSAGE);
	}

	/**
	 * Suite running the test with the {@link PersonRoleCache} switched on.
	 */
	public static Test suite() {
		Test test = KBSetup.getSingleKBTest(TestPersonRoleCache.class,
			ServiceTestSetup.createStarterFactoryForModules(
				AccessManager.Module.INSTANCE,
				TLSecurityDeviceManager.Module.INSTANCE,
				PersonManager.Module.INSTANCE));
		String config = CustomPropertiesDecorator.createFileName(TestPersonRoleCache.class,
			TestPersonRoleCache.class.getSimpleName() + FileUtilities.XML_FILE_ENDING);
		return TLTestSetup.createTLTestSetup(
			TestUtils.doNotMerge(new CustomPropertiesSetup(test, config, true)));
	}

}
