/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.boundsec.manager.coverage;

import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.element.util.ElementWebTestSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.element.boundsec.manager.ElementAccessManager;
import com.top_logic.element.boundsec.manager.coverage.FindingKind;
import com.top_logic.element.boundsec.manager.coverage.SecurityCoverageAnalysis;
import com.top_logic.element.boundsec.manager.coverage.TypeCoverage;
import com.top_logic.model.TLClass;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.security.SecurityConfigurationService.ModelAccessRights;
import com.top_logic.model.security.SecurityConfigurationService.TLClassAccessRights;
import com.top_logic.model.security.SecurityConfigurationService.TLSingletonAccessRights;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.model.ModelService;

/**
 * Test of the {@link SecurityCoverageAnalysis} for a type whose singleton has grants of its own: the
 * grants of the singleton count for the type.
 */
@SuppressWarnings("javadoc")
public class TestSingletonCoverage extends BasicTestCase {

	private static final String ROOT_TYPE = "SecurityStructure:Root";

	private static final String ROLE = "TestSecurityCoverage.Reader";

	/** The type declaring Finish, without any grant. */
	private static final String ROOT_ENTRY = "<class name='" + ROOT_TYPE + "'>"
		+ "<operations><operation name='Finish'/></operations></class>";

	public void testWithoutSingletonGrants() throws Exception {
		TypeCoverage coverage = analyze(ROOT_ENTRY);
		assertTrue(coverage.toString(), coverage.hasFinding(FindingKind.NO_READ_GRANT));
		assertTrue(coverage.toString(), coverage.hasFinding(FindingKind.UNGRANTED_OPERATION));
	}

	public void testSingletonGrantsCount() throws Exception {
		TypeCoverage coverage = analyze(ROOT_ENTRY,
			"<singleton name='SecurityStructure#ROOT'>"
				+ "<grant operation='Read' roles='" + ROLE + "'/>"
				+ "<grant operation='Finish' roles='" + ROLE + "'/></singleton>");
		assertFalse("The singleton is granted Read: " + coverage, coverage.hasFinding(FindingKind.NO_READ_GRANT));
		assertFalse("The singleton is granted Finish: " + coverage,
			coverage.hasFinding(FindingKind.UNGRANTED_OPERATION));
	}

	public void testSingletonRevocationCountsNothing() throws Exception {
		TypeCoverage coverage = analyze(ROOT_ENTRY,
			"<singleton name='SecurityStructure#ROOT'><revoke operation='Read'/></singleton>");
		assertTrue(coverage.toString(), coverage.hasFinding(FindingKind.NO_READ_GRANT));
		assertTrue(coverage.toString(), coverage.hasFinding(FindingKind.UNGRANTED_OPERATION));
	}

	/**
	 * Analyzes {@link #ROOT_TYPE} with a {@link SecurityConfigurationService} of the given entries
	 * alone.
	 */
	private static TypeCoverage analyze(String... entries) throws Exception {
		SecurityConfigurationService.Config config =
			TypedConfiguration.newConfigItem(SecurityConfigurationService.Config.class);
		for (String xml : entries) {
			Class<? extends ModelAccessRights> type =
				xml.startsWith("<singleton") ? TLSingletonAccessRights.class : TLClassAccessRights.class;
			String tag = xml.startsWith("<singleton") ? "singleton" : "class";
			ModelAccessRights entry = TypedConfiguration.parse(tag, type, CharacterContents.newContent(xml));
			config.getSecurityConfig().put(entry.getName(), entry);
		}
		BufferingProtocol log = new BufferingProtocol();
		SecurityConfigurationService rights =
			new SecurityConfigurationService(new DefaultInstantiationContext(log), config);
		assertTrue(log.getErrors().toString(), log.getErrors().isEmpty());

		SecurityCoverageAnalysis analysis = new SecurityCoverageAnalysis(ModelService.getApplicationModel(),
			(ElementAccessManager) AccessManager.getInstance(), rights, Set.of());
		return analysis.analyze((TLClass) TLModelUtil.findType(ROOT_TYPE));
	}

	/** Return the suite of tests to perform. */
	public static Test suite() {
		return ElementWebTestSetup.createElementWebTestSetup(new TestSuite(TestSingletonCoverage.class));
	}

}
