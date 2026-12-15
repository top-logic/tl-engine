/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.boundsec.manager.coverage;

import java.util.Collections;
import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.element.util.ElementWebTestSetup;

import com.top_logic.base.security.device.TLSecurityDeviceManager;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContent;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.boundsec.wrap.BoundedRole;

/**
 * Test for a <code>&lt;revoke&gt;</code> with roles in the attribute rights of a
 * {@link SecurityConfigurationService.TLPartAccessRights}: it needs a preceding grant of the
 * operation on the attribute, otherwise the configuration is rejected.
 */
@SuppressWarnings("javadoc")
public class TestPartRevoke extends BasicTestCase {

	private static final String TYPE = "TestSecurityCoverage:PartOfCovered";

	private static final String ATTRIBUTE = TYPE + "#name";

	private static final String ROLE_R = "TestSecurityCoverage.Reader";

	private static final String ROLE_S = "TestSecurityCoverage.Direct";

	private static final String CLASS_GRANT =
		"<class name='" + TYPE + "'><grant operation='Read' roles='" + ROLE_R + "'/></class>";

	private static final String REVOKE_R = "<revoke operation='Read' roles='" + ROLE_R + "'/>";

	/**
	 * A revocation with roles on an attribute that is not restricted is a configuration error
	 * naming the attribute and the operation.
	 */
	public void testRevokeWithoutGrantIsError() throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		newService(log, layer(CLASS_GRANT + part(REVOKE_R)));
		List<String> errors = log.getErrors();
		assertEquals(errors.toString(), 1, errors.size());
		String error = errors.get(0);
		assertTrue(error, error.contains(ATTRIBUTE));
		assertTrue(error, error.contains(SimpleBoundCommandGroup.READ.getID()));
	}

	/**
	 * A revocation after a revocation without roles has no entry to take roles from either.
	 */
	public void testRevokeAfterDroppedEntryIsError() throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		newService(log, layer(part("<grant operation='Read' roles='" + ROLE_R + "'/>"
			+ "<revoke operation='Read'/>" + REVOKE_R)));
		assertEquals(log.getErrors().toString(), 1, log.getErrors().size());
	}

	public void testRevokeAfterGrant() throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		SecurityConfigurationService service = newService(log,
			layer(CLASS_GRANT + part("<grant operation='Read' roles='" + ROLE_R + ", " + ROLE_S + "'/>" + REVOKE_R)));
		assertNoErrors(log);
		assertReaders(service, Set.of(role(ROLE_S)));
	}

	public void testRevokeAfterGrantOfUnderlyingLayer() throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		SecurityConfigurationService service = newService(log,
			layer(CLASS_GRANT + part("<grant operation='Read' roles='" + ROLE_R + ", " + ROLE_S + "'/>")),
			layer(part(REVOKE_R)));
		assertNoErrors(log);
		assertReaders(service, Set.of(role(ROLE_S)));
	}

	public void testRevokeInLayerBelowGrantIsError() throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		newService(log,
			layer(CLASS_GRANT + part(REVOKE_R)),
			layer(part("<grant operation='Read' roles='" + ROLE_R + ", " + ROLE_S + "'/>")));
		assertEquals(log.getErrors().toString(), 1, log.getErrors().size());
	}

	/**
	 * A grant without roles denies the attribute to all roles, also to a role granted the
	 * operation on the class.
	 */
	public void testGrantWithoutRolesDeniesAttribute() throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		SecurityConfigurationService service =
			newService(log, layer(CLASS_GRANT + part("<grant operation='Read' roles=''/>")));
		assertNoErrors(log);
		assertTrue(service.getAllowedRoles(type(), SimpleBoundCommandGroup.READ).contains(role(ROLE_R)));
		assertReaders(service, Collections.emptySet());
	}

	/**
	 * A revocation without roles lifts the restriction of the attribute, also without a grant.
	 */
	public void testRevokeWithoutRolesLiftsRestriction() throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		SecurityConfigurationService service =
			newService(log, layer(CLASS_GRANT + part("<revoke operation='Read'/>")));
		assertNoErrors(log);
		assertFalse(service.hasGrant(type(), attribute(), SimpleBoundCommandGroup.READ));

		BufferingProtocol afterGrantLog = new BufferingProtocol();
		SecurityConfigurationService afterGrant = newService(afterGrantLog,
			layer(CLASS_GRANT + part("<grant operation='Read' roles='" + ROLE_S + "'/><revoke operation='Read'/>")));
		assertNoErrors(afterGrantLog);
		assertFalse(afterGrant.hasGrant(type(), attribute(), SimpleBoundCommandGroup.READ));
	}

	/**
	 * On a class, a revocation with roles of an operation without entry is no error and has no
	 * effect.
	 */
	public void testRevokeWithoutGrantOnClassIsIgnored() throws Exception {
		BufferingProtocol log = new BufferingProtocol();
		SecurityConfigurationService service =
			newService(log, layer("<class name='" + TYPE + "'>" + REVOKE_R + "</class>"));
		assertNoErrors(log);
		assertFalse(service.getAllowedRoles(type(), SimpleBoundCommandGroup.READ).contains(role(ROLE_R)));
	}

	private static void assertReaders(SecurityConfigurationService service, Set<BoundedRole> expected) {
		assertTrue(service.hasGrant(type(), attribute(), SimpleBoundCommandGroup.READ));
		assertEquals(expected, service.getAllowedRoles(type(), attribute(), SimpleBoundCommandGroup.READ));
	}

	private static void assertNoErrors(BufferingProtocol log) {
		assertTrue(log.getErrors().toString(), log.getErrors().isEmpty());
	}

	private static String part(String rules) {
		return "<part name='" + ATTRIBUTE + "'>" + rules + "</part>";
	}

	private static CharacterContent layer(String entries) {
		return CharacterContents.newContent(
			"<config><security-config>" + entries + "</security-config></config>");
	}

	/**
	 * Instantiates the service from the given configuration layers, read on top of each other as
	 * the layers of an application.
	 */
	private static SecurityConfigurationService newService(BufferingProtocol log, CharacterContent... layers)
			throws Exception {
		ConfigurationReader reader = new ConfigurationReader(new DefaultInstantiationContext(log),
			Collections.singletonMap("config",
				TypedConfiguration.getConfigurationDescriptor(SecurityConfigurationService.Config.class)));
		SecurityConfigurationService.Config config =
			(SecurityConfigurationService.Config) reader.setSources(layers).read();
		return new SecurityConfigurationService(new DefaultInstantiationContext(log), config);
	}

	private static TLClass type() {
		return (TLClass) TLModelUtil.findType(TYPE);
	}

	private static TLStructuredTypePart attribute() {
		return TLModelUtil.findPart(ATTRIBUTE);
	}

	private static BoundedRole role(String name) {
		return BoundedRole.getRoleByName(name);
	}

	public static Test suite() {
		Test suite = ServiceTestSetup.createSetup(new TestSuite(TestPartRevoke.class),
			TLSecurityDeviceManager.Module.INSTANCE, PersonManager.Module.INSTANCE);
		return ElementWebTestSetup.createElementWebTestSetup(suite);
	}

}
