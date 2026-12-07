/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.dsa.ldap;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.config.AbstractTypedConfigurationTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.base.security.util.CryptSupport;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.constraint.check.ConstraintChecker;
import com.top_logic.basic.config.constraint.check.ConstraintFailure;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.util.error.TopLogicException;

/**
 * Tests the connection values of a {@link ServiceProviderInfo.Config}: the URL, the master
 * principal and the base DN of a {@link LDAPAccessService} read from XML must not be empty, and an
 * empty access group is not a group to read the users from.
 */
@SuppressWarnings("javadoc")
public class TestServiceProviderInfo extends AbstractTypedConfigurationTestCase {

	private static final String ROOT_TAG = "access-service";

	private static final String URL = "ldap://localhost:389";

	private static final String PRINCIPAL = "master@test";

	private static final String BASE_DN = "DC=test";

	private static final String FILTER = "(objectClass=Person)";

	private static final String GROUP_ID = "CN=users";

	private static final String GROUP_BASE = "OU=groups,DC=test";

	public void testAllValuesSet() throws Exception {
		assertEquals(List.of(), failures(xml(URL, PRINCIPAL, BASE_DN, "")));
	}

	public void testEmptyProviderUrl() throws Exception {
		assertFailure(ServiceProviderInfo.Config.PROVIDER_URL, xml("", PRINCIPAL, BASE_DN, ""));
	}

	public void testEmptyMasterPrincipal() throws Exception {
		assertFailure(ServiceProviderInfo.Config.MASTER_PRINCIPAL, xml(URL, " ", BASE_DN, ""));
	}

	public void testEmptyBaseDn() throws Exception {
		assertFailure(ServiceProviderInfo.Config.BASE_DN, xml(URL, PRINCIPAL, "", ""));
	}

	/** Without a non-empty access group, the users are searched by the filter below the base DN. */
	public void testEmptyAccessGroupIgnored() throws Exception {
		RecordingService service = service(xml(URL, PRINCIPAL, BASE_DN, group("") + group("")));
		service.getAllGroupMembers(false);
		assertEquals(List.of(BASE_DN + " " + FILTER), service.getQueries());
	}

	/**
	 * Only the non-empty access group is looked up; the empty directory does not contain it.
	 */
	public void testEmptyAccessGroupBesideGroup() throws Exception {
		RecordingService service =
			service(xml(URL, PRINCIPAL, BASE_DN, group("") + group(GROUP_ID + "," + GROUP_BASE)));
		try {
			service.getAllGroupMembers(false);
			fail("Group not in the directory.");
		} catch (TopLogicException ex) {
			// Expected.
		}
		assertEquals(List.of(GROUP_BASE + " " + GROUP_ID), service.getQueries());
	}

	private void assertFailure(String property, String xml) throws Exception {
		List<ConstraintFailure> failures = failures(xml);
		assertEquals("Failures: " + failures, 1, failures.size());
		assertEquals(property, failures.get(0).getContextProperty().getPropertyName());
	}

	private List<ConstraintFailure> failures(String xml) throws Exception {
		LDAPAccessService.Config config = read(xml);
		ConstraintChecker checker = new ConstraintChecker();
		checker.check(config);
		return checker.getFailures();
	}

	private RecordingService service(String xml) throws Exception {
		LDAPAccessService.Config config = read(xml);
		return new RecordingService(config);
	}

	private static String group(String name) {
		return "<access-group name='" + name + "'/>";
	}

	private static String xml(String url, String principal, String baseDn, String groups) {
		return "<" + ROOT_TAG
			+ " " + ServiceProviderInfo.Config.PROVIDER_URL + "='" + url + "'"
			+ " " + ServiceProviderInfo.Config.MASTER_PRINCIPAL + "='" + principal + "'"
			+ " " + ServiceProviderInfo.Config.BASE_DN + "='" + baseDn + "'"
			+ " " + LDAPAccessService.Config.ATTRIB_FILTER_NAME + "='" + FILTER + "'"
			+ "><" + LDAPAccessService.Config.ACCESS_GROUPS_NAME + ">" + groups
			+ "</" + LDAPAccessService.Config.ACCESS_GROUPS_NAME + "></" + ROOT_TAG + ">";
	}

	/**
	 * {@link LDAPAccessService} recording the search base and pattern of its queries instead of
	 * contacting a directory server.
	 */
	static class RecordingService extends LDAPAccessService {

		private final List<String> _queries = new ArrayList<>();

		RecordingService(Config config) {
			super("test", config, null);
		}

		@Override
		public Enumeration executeQuery(String searchDN, String pattern, String[] attributes, int searchScope) {
			_queries.add(searchDN + " " + pattern);
			return Collections.emptyEnumeration();
		}

		List<String> getQueries() {
			return _queries;
		}

	}

	@Override
	protected Map<String, ConfigurationDescriptor> getDescriptors() {
		return Collections.singletonMap(ROOT_TAG,
			TypedConfiguration.getConfigurationDescriptor(LDAPAccessService.Config.class));
	}

	public static Test suite() {
		return TLTestSetup.createTLTestSetup(
			ServiceTestSetup.createSetup(TestServiceProviderInfo.class, CryptSupport.Module.INSTANCE,
				SecretStoreService.Module.INSTANCE));
	}

}
