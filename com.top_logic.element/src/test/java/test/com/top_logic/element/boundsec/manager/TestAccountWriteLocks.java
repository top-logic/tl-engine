/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.boundsec.manager;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.util.ElementWebTestSetup;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.AbstractWrapper;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.TLContextManager;

/**
 * Test of the write locks on the attributes of an account, against the security configuration the
 * module ships.
 *
 * <p>
 * The owner of an account holds the role <code>PersonalProfile</code> on it, which is granted
 * <code>Write</code> on the type. The attributes that decide who the user is and what the user may
 * do are write-locked for everybody but administrators.
 * </p>
 */
public class TestAccountWriteLocks extends BasicTestCase {

	private static final String TIMEZONE_ATTR = "timezone";

	private static final String REPRESENTATIVE_GROUP_ATTR = "representativeGroup";

	/**
	 * The role the test application grants <code>Write</code> on {@link Person#LOCKED_ATTR} of an
	 * account, on top of the lock of the module.
	 */
	private static final String USER_ADMIN_ROLE = "TestAccountWriteLocks.UserAdmin";

	/**
	 * The attributes of an account nobody but an administrator may write.
	 */
	private static final List<String> LOCKED = List.of(
		AbstractWrapper.NAME_ATTRIBUTE,
		Person.AUTHENTICATION_DEVICE_ID,
		Person.LOCKED_ATTR,
		Person.RESTRICTED_USER,
		Person.MFA_REQUIREMENT_ATTR,
		REPRESENTATIVE_GROUP_ATTR,
		Person.ATTR_UNUSED_NOTIFIED,
		Person.ADMIN_ATTR);

	/**
	 * The attributes of an account its owner may write.
	 */
	private static final List<String> SELF_SERVICE = List.of(
		Person.LANGUAGE_ATTR,
		Person.COUNTRY_ATTR,
		TIMEZONE_ATTR,
		Person.MFA_SECRET_ATTR);

	private Person _owner;

	private Person _other;

	private Person _admin;

	private Person _userAdmin;

	private final List<Person> _accounts = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		inTransaction(() -> {
			_owner = createAccount("writeLocksOwner");
			_other = createAccount("writeLocksOther");
			_admin = createAccount("writeLocksAdmin");
			_admin.setAdmin(true);
			_userAdmin = createAccount("writeLocksUserAdmin");
		});
		inTransaction(() -> {
			BoundedRole userAdminRole = BoundedRole.getRoleByName(USER_ADMIN_ROLE);
			assertNotNull("No role " + USER_ADMIN_ROLE, userAdminRole);
			BoundedRole.assignRole(_owner, _userAdmin, userAdminRole);
		});
	}

	@Override
	protected void tearDown() throws Exception {
		inTransaction(() -> {
			for (Person account : _accounts) {
				BoundedRole.removeRoleAssignments(account);
				Group representativeGroup = account.getRepresentativeGroup();
				account.tDelete();
				if (representativeGroup != null && representativeGroup.tValid()) {
					representativeGroup.tDelete();
				}
			}
		});
		_accounts.clear();

		super.tearDown();
	}

	/**
	 * Runs the test body with checked security: the fixture is created in the system context of the
	 * test, access for an explicitly given person is only checked outside a system context.
	 */
	@Override
	protected void runTest() throws Throwable {
		TLContextManager.<Void, Throwable, RuntimeException> inPersonContext(null, () -> {
			super.runTest();
			return null;
		});
	}

	/**
	 * The fixture: the owner is no administrator and holds the class right the locks restrict.
	 */
	public void testOwnerWritesOwnAccount() {
		assertFalse(_owner.isAdmin());
		assertTrue("The owner of an account may write it.",
			rights().isAllowed(_owner, _owner, SimpleBoundCommandGroup.WRITE));
	}

	/**
	 * The owner cannot write a locked attribute of the own account.
	 */
	public void testOwnerCannotWriteLockedAttributes() {
		for (String attribute : LOCKED) {
			assertFalse("The owner must not write the locked attribute '" + attribute + "' of the own account.",
				mayWrite(_owner, _owner, attribute));
		}
	}

	/**
	 * The owner still writes the settings of the own account and the secret of the multi-factor
	 * authentication.
	 */
	public void testOwnerWritesSelfServiceAttributes() {
		for (String attribute : SELF_SERVICE) {
			assertTrue("The owner may write the attribute '" + attribute + "' of the own account.",
				mayWrite(_owner, _owner, attribute));
		}
	}

	/**
	 * A user writes no attribute of the account of another user.
	 */
	public void testNoAttributeOfForeignAccount() {
		assertFalse(rights().isAllowed(_owner, _other, SimpleBoundCommandGroup.WRITE));
		for (TLStructuredTypePart attribute : _other.tType().getAllParts()) {
			assertFalse("A user must not write the attribute '" + attribute.getName() + "' of a foreign account.",
				rights().isAllowed(_owner, _other, attribute, SimpleBoundCommandGroup.WRITE));
		}
	}

	/**
	 * An administrator writes the locked attributes, of the own and of any other account.
	 */
	public void testAdministratorWritesLockedAttributes() {
		assertTrue(_admin.isAdmin());
		for (String attribute : LOCKED) {
			assertTrue("An administrator may write the locked attribute '" + attribute + "'.",
				mayWrite(_admin, _owner, attribute));
			assertTrue("An administrator may write the locked attribute '" + attribute + "' of the own account.",
				mayWrite(_admin, _admin, attribute));
		}
	}

	/**
	 * A role the application grants <code>Write</code> on a locked attribute writes that attribute
	 * of the accounts it is held on, and nothing else: the grant of the application adds the role to
	 * the lock of the module instead of lifting the lock.
	 */
	public void testApplicationRoleWritesGrantedLockedAttribute() {
		assertFalse(_userAdmin.isAdmin());
		assertTrue("The role granted Write on the locked attribute writes it.",
			mayWrite(_userAdmin, _owner, Person.LOCKED_ATTR));

		assertFalse("The owner without the role must not write the attribute.",
			mayWrite(_owner, _owner, Person.LOCKED_ATTR));
		for (String attribute : LOCKED) {
			if (attribute.equals(Person.LOCKED_ATTR)) {
				continue;
			}
			assertFalse("The role must not write the locked attribute '" + attribute + "' it is not granted.",
				mayWrite(_userAdmin, _owner, attribute));
		}
		assertFalse("The role is not held on another account.",
			mayWrite(_userAdmin, _other, Person.LOCKED_ATTR));
	}

	private static boolean mayWrite(Person person, Person account, String attributeName) {
		TLStructuredTypePart attribute = account.tType().getPart(attributeName);
		assertNotNull("No attribute '" + attributeName + "' in " + account.tType(), attribute);
		return rights().isAllowed(person, account, attribute, SimpleBoundCommandGroup.WRITE);
	}

	private static ModelAccessRights rights() {
		return ModelAccessRights.getInstance();
	}

	private Person createAccount(String name) {
		Person result =
			Person.create(kb(), name, TLSecurityDeviceManager.getInstance().getDefaultAuthenticationDevice());
		_accounts.add(result);
		return result;
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	private static void inTransaction(Runnable modification) {
		ThreadContext.withoutSecurityChecks(() -> {
			try (Transaction tx = kb().beginTransaction()) {
				modification.run();
				tx.commit();
			}
		});
	}

	/**
	 * The suite of tests to perform.
	 */
	public static Test suite() {
		Test suite = ServiceTestSetup.createSetup(new TestSuite(TestAccountWriteLocks.class),
			TLSecurityDeviceManager.Module.INSTANCE, PersonManager.Module.INSTANCE);
		return ElementWebTestSetup.createElementWebTestSetup(suite);
	}

}
