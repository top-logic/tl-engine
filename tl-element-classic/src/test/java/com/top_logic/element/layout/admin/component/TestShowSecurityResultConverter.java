/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.admin.component;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.util.ElementWebTestSetup;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.basic.TLID;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.element.boundsec.manager.StorageAccessManager;
import com.top_logic.element.boundsec.manager.rule.RoleProvider;
import com.top_logic.knowledge.security.SecurityStorage;
import com.top_logic.knowledge.service.CommitHandler;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.StorageException;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.model.ModelService;

/**
 * Test for {@link ShowSecurityResultConverter}.
 */
@SuppressWarnings("javadoc")
public class TestShowSecurityResultConverter extends BasicTestCase {

	private static final String TYPE = "TestDiscoverForm:Holder";

	private static final String OWNER = "owner";

	/** Identifier of the rule giving the role {@link #ROLE} to the {@link #OWNER} of an object. */
	private static final String RULE = "TestDiscoverForm_holder";

	private static final String ROLE = "TestDiscoverForm.Editor";

	/** Number no role rule has. */
	private static final int UNKNOWN_REASON = 30000;

	private Person _account;

	private Group _group;

	private BoundedRole _role;

	private TLObject _owned;

	private TLObject _assigned;

	private TLObject _other;

	/** The number of rows existing without those a test adds. */
	private int _initialRows;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_initialRows = convert(false).size();
		inTransaction(() -> {
			_account = Person.create(kb(), "showSecurityOwner",
				TLSecurityDeviceManager.getInstance().getAuthenticationDevice("dbSecurity"));
			_group = Group.createGroup("showSecurityGroup");
			_role = BoundedRole.getRoleByName(ROLE);
			_owned = createObject();
			_owned.tUpdateByName(OWNER, _account);
			_assigned = createObject();
			_other = createObject();
			BoundedRole.assignRole(_assigned, _group, _role);
		});
		_initialRows = convert(false).size() - 2;
	}

	@Override
	protected void tearDown() throws Exception {
		inTransaction(() -> {
			_owned.tDelete();
			_assigned.tDelete();
			_other.tDelete();
			_group.tDelete();
			_account.getRepresentativeGroup().tDelete();
			_account.tDelete();
		});
		super.tearDown();
	}

	public void testResolvedRows() {
		List<SecurityRow> rows = convert(false);

		SecurityRow byRule = row(rows, _owned);
		assertEquals(_account.getRepresentativeGroup(), byRule.getTarget());
		assertEquals(_role, byRule.getRole());
		assertEquals(RULE, ((RoleProvider) byRule.getReason()).getConfigId());

		SecurityRow direct = row(rows, _assigned);
		assertEquals(_group, direct.getTarget());
		assertEquals(_role, direct.getRole());
		assertEquals(SecurityStorage.REASON_HAS_ROLE, direct.getReason());
	}

	/**
	 * An entry whose group, object or role was deleted has no row, whatever its reason is.
	 */
	public void testNoRowsOfDeletedObjects() {
		int ruleNumber = ruleNumber();
		TLID[] deleted = new TLID[3];
		TLObject[] toDelete = new TLObject[3];
		inTransaction(() -> {
			toDelete[0] = Group.createGroup("showSecurityDeletedGroup");
			toDelete[1] = createObject();
			toDelete[2] = BoundedRole.createBoundedRole("showSecurityDeletedRole");
		});
		inTransaction(() -> {
			for (int n = 0; n < deleted.length; n++) {
				deleted[n] = toDelete[n].tIdLocal();
				toDelete[n].tDelete();
			}
		});

		TLID group = _group.tIdLocal();
		TLID object = _other.tIdLocal();
		TLID role = _role.tIdLocal();
		int[] reasons = { ruleNumber, SecurityStorage.REASON_HAS_ROLE.intValue(), UNKNOWN_REASON };
		inTransaction(() -> {
			for (int reason : reasons) {
				insert(deleted[0], object, role, reason);
				insert(group, deleted[1], role, reason);
				insert(group, object, deleted[2], reason);
			}
		});
		try {
			List<SecurityRow> rows = convert(false);
			for (SecurityRow row : rows) {
				assertFalse("Row of a deleted object: " + row.getTarget() + ", " + row.getBO() + ", " + row.getRole(),
					isUnresolved(row.getTarget()) || isUnresolved(row.getBO()) || isUnresolved(row.getRole()));
			}
			assertEquals(_initialRows + 2, rows.size());
			assertEquals("The raw rows are shown as they are.", _initialRows + 2 + 3 * reasons.length,
				convert(true).size());
		} finally {
			inTransaction(() -> remove(deleted[0]));
		}
	}

	/**
	 * An entry of existing objects is effective, also if its reason is not known (any more). It must
	 * not be hidden.
	 */
	public void testRowsWithoutKnownSource() {
		inTransaction(() -> insert(_group.tIdLocal(), _other.tIdLocal(), _role.tIdLocal(), UNKNOWN_REASON));
		assertUnknownSource(Short.valueOf((short) UNKNOWN_REASON));

		// A direct entry without the role assignment it was created for.
		inTransaction(() -> {
			remove(_group.tIdLocal(), _other.tIdLocal());
			insert(_group.tIdLocal(), _other.tIdLocal(), _role.tIdLocal(),
				SecurityStorage.REASON_HAS_ROLE.intValue());
		});
		assertUnknownSource(SecurityStorage.REASON_HAS_ROLE);
	}

	private void assertUnknownSource(Short reason) {
		List<SecurityRow> rows = convert(false);
		assertEquals(_initialRows + 3, rows.size());
		SecurityRow row = row(rows, _other);
		assertEquals(_group, row.getTarget());
		assertEquals(_role, row.getRole());
		assertEquals(reason, row.getReason());
	}

	private static boolean isUnresolved(Object value) {
		return value == null || value instanceof TLID;
	}

	private static SecurityRow row(List<SecurityRow> rows, TLObject object) {
		List<SecurityRow> result = new ArrayList<>();
		for (SecurityRow row : rows) {
			if (object.equals(row.getBO())) {
				result.add(row);
			}
		}
		assertEquals("Rows of " + object, 1, result.size());
		return result.get(0);
	}

	private static List<SecurityRow> convert(boolean simpleMode) {
		return ThreadContext.inSystemContext(TestShowSecurityResultConverter.class,
			() -> new ShowSecurityResultConverter().convert(new ShowSecurityQuery().query(null, null, null, null),
				simpleMode));
	}

	private static int ruleNumber() {
		StorageAccessManager accessManager = (StorageAccessManager) AccessManager.getInstance();
		return accessManager.getRules((TLClass) TLModelUtil.findType(TYPE)).stream()
			.filter(rule -> RULE.equals(rule.getConfigId()))
			.mapToInt(rule -> accessManager.getPersitancyId(rule).intValue())
			.findFirst().getAsInt();
	}

	/** Adds an entry to the storage in the current transaction. */
	private static void insert(TLID group, TLID object, TLID role, int reason) {
		try {
			assertTrue(storage().insert(new Object[] { group, object, role, Integer.valueOf(reason) }));
		} catch (StorageException ex) {
			throw new RuntimeException(ex);
		}
	}

	private static void remove(TLID group) {
		remove(group, null);
	}

	private static void remove(TLID group, TLID object) {
		try {
			storage().remove(new Object[] { group, object, null, null });
		} catch (StorageException ex) {
			throw new RuntimeException(ex);
		}
	}

	private static SecurityStorage storage() {
		SecurityStorage result = ((StorageAccessManager) AccessManager.getInstance()).getSecurityStorage();
		result.begin((CommitHandler) kb());
		return result;
	}

	private static TLObject createObject() {
		return ModelService.getInstance().getFactory().createObject((TLClass) TLModelUtil.findType(TYPE));
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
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

	/** Return the suite of tests to perform. */
	public static Test suite() {
		return ElementWebTestSetup.createElementWebTestSetup(ServiceTestSetup.createSetup(
			new TestSuite(TestShowSecurityResultConverter.class), TLSecurityDeviceManager.Module.INSTANCE,
			PersonManager.Module.INSTANCE));
	}

}
