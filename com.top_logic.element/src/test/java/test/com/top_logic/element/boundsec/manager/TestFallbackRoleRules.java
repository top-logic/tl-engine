/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.boundsec.manager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.element.util.ElementWebTestSetup;

import com.top_logic.basic.TLID;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.element.boundsec.manager.StorageAccessManager;
import com.top_logic.element.boundsec.manager.rule.PathElement;
import com.top_logic.element.boundsec.manager.rule.PathNavigation;
import com.top_logic.element.boundsec.manager.rule.config.PathElementConfig;
import com.top_logic.element.boundsec.manager.rule.config.RoleRuleConfig;
import com.top_logic.element.meta.AttributeWithFallbackStorage;
import com.top_logic.knowledge.security.SecurityStorage.StorageEntry;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.BoundObject;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.model.ModelService;

/**
 * Test of role rules navigating a reference with {@link AttributeWithFallbackStorage}: the security
 * storage follows a change of the storage attribute and of the fallback attribute of the reference,
 * although the reference itself reports no change.
 *
 * <p>
 * The rules are delivered by the {@link TestingRoleRuleContributor} of the test application. A
 * forward rule grants the role on a holder to the groups of the items in its fallback reference, a
 * backwards rule grants the role on an item to the groups of the holders referencing it.
 * </p>
 *
 * @see PathNavigation#getRelevantParts()
 */
@SuppressWarnings("javadoc")
public class TestFallbackRoleRules extends BasicTestCase {

	private static final String MODULE = "TestFallbackRoleRules";

	private static final String HOLDER = MODULE + ":Holder";

	private static final String ITEM = MODULE + ":Item";

	private static final String ITEMS = HOLDER + "#items";

	private static final String HOLDER_GROUP = HOLDER + "#group";

	private static final String ITEM_GROUP = ITEM + "#group";

	private static final String OWN_ITEMS = "ownItems";

	private static final String DEFAULT_ITEMS = "defaultItems";

	private static final String GROUP = "group";

	private static final String ROLE = "TestFallbackRoleRules.Reader";

	private static final String FORWARD_RULE = "fallbackForward";

	private static final String BACKWARD_RULE = "fallbackBackward";

	private final List<TLObject> _created = new ArrayList<>();

	private BoundedRole _role;

	private TLObject _holder;

	private TLObject _a;

	private TLObject _b;

	private Group _holderGroup;

	private Group _groupA;

	private Group _groupB;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		inTransaction(() -> {
			_role = BoundedRole.getRoleByName(ROLE);
			assertNotNull(_role);
			_holderGroup = group("fallbackHolder");
			_groupA = group("fallbackA");
			_groupB = group("fallbackB");
			_a = create(ITEM);
			_a.tUpdateByName(GROUP, _groupA);
			_b = create(ITEM);
			_b.tUpdateByName(GROUP, _groupB);
			_holder = create(HOLDER);
			_holder.tUpdateByName(GROUP, _holderGroup);
			_holder.tUpdateByName(DEFAULT_ITEMS, Set.of(_a));
		});
		TestingRoleRuleContributor.setRules(List.of(
			rule(FORWARD_RULE, HOLDER, step(ITEMS, false), step(ITEM_GROUP, false)),
			rule(BACKWARD_RULE, ITEM, step(ITEMS, true), step(HOLDER_GROUP, false))));
		inSystemContext(() -> assertTrue(accessManager().reloadRoleRules()));
	}

	@Override
	protected void tearDown() throws Exception {
		TestingRoleRuleContributor.setRules(Collections.emptyList());
		inSystemContext(() -> assertTrue(accessManager().reloadRoleRules()));
		inTransaction(() -> {
			Collections.reverse(_created);
			for (TLObject object : _created) {
				object.tDelete();
			}
		});
		_created.clear();
		super.tearDown();
	}

	public void testStorageAndFallbackChanges() {
		assertRoles("The holder inherits item a.", Set.of(_groupA), Set.of(_holderGroup), Set.of());

		inTransaction(() -> _holder.tUpdateByName(OWN_ITEMS, Set.of(_b)));
		assertRoles("The explicit value b hides the fallback value a.", Set.of(_groupB), Set.of(), Set.of(_holderGroup));

		inTransaction(() -> _holder.tUpdateByName(DEFAULT_ITEMS, Set.of(_a, _b)));
		assertRoles("A change of a hidden fallback value changes nothing.", Set.of(_groupB), Set.of(),
			Set.of(_holderGroup));

		inTransaction(() -> _holder.tUpdateByName(DEFAULT_ITEMS, Set.of()));
		assertRoles("A change of a hidden fallback value changes nothing.", Set.of(_groupB), Set.of(),
			Set.of(_holderGroup));

		inTransaction(() -> _holder.tUpdateByName(OWN_ITEMS, Set.of()));
		assertRoles("Without explicit value, the empty fallback value applies.", Set.of(), Set.of(), Set.of());

		inTransaction(() -> _holder.tUpdateByName(DEFAULT_ITEMS, Set.of(_a)));
		assertRoles("The holder inherits the changed fallback value.", Set.of(_groupA), Set.of(_holderGroup),
			Set.of());

		inTransaction(() -> _holder.tUpdateByName(DEFAULT_ITEMS, Set.of(_b)));
		assertRoles("The holder inherits the changed fallback value.", Set.of(_groupB), Set.of(),
			Set.of(_holderGroup));

		inTransaction(() -> _holder.tUpdateByName(OWN_ITEMS, Set.of(_a)));
		assertRoles("The explicit value a hides the fallback value b.", Set.of(_groupA), Set.of(_holderGroup),
			Set.of());
	}

	/**
	 * Asserts the groups having the role on the holder and on the items.
	 */
	private void assertRoles(String message, Set<Group> onHolder, Set<Group> onA, Set<Group> onB) {
		Map<TLID, Set<TLID>> expected = new HashMap<>();
		expected.put(id(_holder), ids(onHolder));
		expected.put(id(_a), ids(onA));
		expected.put(id(_b), ids(onB));

		Map<TLID, Set<TLID>> actual = new HashMap<>();
		for (TLID id : expected.keySet()) {
			actual.put(id, new HashSet<>());
		}
		inSystemContext(() -> {
			try {
				for (StorageEntry entry : accessManager().getSecurityStorage().getEntries(null,
					new ArrayList<>(expected.keySet()), null)) {
					if (entry.role().equals(_role.tIdLocal())) {
						actual.get(entry.businessObject()).add(entry.group());
					}
				}
			} catch (Exception ex) {
				throw new RuntimeException(ex);
			}
		});
		assertEquals(message, expected, actual);
	}

	private static TLID id(TLObject object) {
		return ((BoundObject) object).getID();
	}

	private static Set<TLID> ids(Set<Group> groups) {
		Set<TLID> result = new HashSet<>();
		for (Group group : groups) {
			result.add(group.tIdLocal());
		}
		return result;
	}

	private Group group(String name) {
		Group result = Group.createGroup(name);
		_created.add(result);
		return result;
	}

	private TLObject create(String typeName) {
		TLObject result = ModelService.getInstance().getFactory().createObject((TLClass) TLModelUtil.findType(typeName));
		_created.add(result);
		return result;
	}

	private static PathElementConfig step(String reference, boolean inverse) {
		PathElementConfig result = TypedConfiguration.newConfigItem(PathElementConfig.class);
		result.setAttribute(TLModelPartRef.ref(reference));
		result.setInverse(inverse);
		return result;
	}

	private static RoleRuleConfig rule(String id, String type, PathElementConfig... steps) {
		RoleRuleConfig result = TypedConfiguration.newConfigItem(RoleRuleConfig.class);
		result.setId(id);
		result.setMetaElement(type);
		result.update(result.descriptor().getProperty(RoleRuleConfig.XML_ATTRIBUTE_ROLE), List.of(ROLE));
		List<PolymorphicConfiguration<? extends PathElement>> elements = new ArrayList<>(List.of(steps));
		result.update(result.descriptor().getProperty(RoleRuleConfig.XML_TAG_PATH_ELEMENT), elements);
		return result;
	}

	private static StorageAccessManager accessManager() {
		return (StorageAccessManager) AccessManager.getInstance();
	}

	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	private static void inSystemContext(Runnable job) {
		ThreadContext.inSystemContext(TestFallbackRoleRules.class, job::run);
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
		return ElementWebTestSetup.createElementWebTestSetup(new TestSuite(TestFallbackRoleRules.class));
	}

}
